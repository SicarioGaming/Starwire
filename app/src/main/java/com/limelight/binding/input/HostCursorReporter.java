package com.limelight.binding.input;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * Talks to the cursord companion on the streaming host. Registers over UDP when a
 * stream starts and heartbeats while it runs; the host replies with the real cursor
 * position, so the client-drawn cursor can track the truth instead of estimating it.
 *
 * Wire format, little-endian:
 *   register: "SCUR" u8 version u8 type=1 u32 nonce
 *   position: "SCUR" u8 version u8 type=2 u32 nonce u32 seq f32 x f32 y
 * Positions are normalized 0-1, origin top-left, y down.
 *
 * Everything degrades silently: no daemon, no packets, and the caller simply never
 * hears a position, falling back to input-driven tracking.
 */
public class HostCursorReporter implements Runnable {
    public static final int CURSORD_PORT = 47642;
    private static final byte[] MAGIC = { 'S', 'C', 'U', 'R' };
    private static final int VERSION = 1;
    private static final int TYPE_REGISTER = 1;
    private static final int TYPE_POSITION = 2;
    private static final int POSITION_PACKET_LENGTH = 22;
    private static final long HEARTBEAT_MS = 2000;
    private static final int RECEIVE_TIMEOUT_MS = 1000;

    public interface PositionListener {
        void onHostCursorPosition(float normalizedX, float normalizedY);
    }

    private final String host;
    private final PositionListener listener;
    private final int nonce;
    private volatile boolean running = true;
    private Thread thread;

    public HostCursorReporter(String host, PositionListener listener) {
        this.host = host;
        this.listener = listener;
        this.nonce = new SecureRandom().nextInt();
    }

    public void start() {
        thread = new Thread(this, "HostCursorReporter");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }

    public static byte[] buildRegisterPacket(int nonce) {
        ByteBuffer buf = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN);
        buf.put(MAGIC);
        buf.put((byte) VERSION);
        buf.put((byte) TYPE_REGISTER);
        buf.putInt(nonce);
        return buf.array();
    }

    /** Returns the normalized position carried by the packet, or null if it isn't
     *  a well-formed position packet for this session. Pure; unit-testable. */
    public static float[] parsePositionPacket(byte[] data, int length, int expectedNonce) {
        if (length < POSITION_PACKET_LENGTH || data.length < POSITION_PACKET_LENGTH) {
            return null;
        }
        ByteBuffer buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        buf.get(magic);
        if (!Arrays.equals(magic, MAGIC)) {
            return null;
        }
        if (buf.get() != VERSION || buf.get() != TYPE_POSITION) {
            return null;
        }
        if (buf.getInt() != expectedNonce) {
            return null;
        }
        buf.getInt(); // sequence: ordering is not needed for a self-correcting position
        float x = buf.getFloat();
        float y = buf.getFloat();
        if (!(x >= 0f && x <= 1f && y >= 0f && y <= 1f)) {
            return null;
        }
        return new float[] { x, y };
    }

    @Override
    public void run() {
        byte[] register = buildRegisterPacket(nonce);
        byte[] receiveBuf = new byte[64];
        long nextHeartbeat = 0;
        InetAddress hostAddress;
        try {
            hostAddress = InetAddress.getByName(host);
        }
        catch (Exception e) {
            return; // Can't resolve the host at all; the feature stays dark
        }
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(RECEIVE_TIMEOUT_MS);
            while (running) {
                long now = System.currentTimeMillis();
                if (now >= nextHeartbeat) {
                    nextHeartbeat = now + HEARTBEAT_MS;
                    try {
                        socket.send(new DatagramPacket(register, register.length, hostAddress, CURSORD_PORT));
                    }
                    catch (Exception ignored) {
                        // Host unreachable this beat; the stream itself will report real trouble
                    }
                }
                try {
                    DatagramPacket packet = new DatagramPacket(receiveBuf, receiveBuf.length);
                    socket.receive(packet);
                    float[] position = parsePositionPacket(packet.getData(), packet.getLength(), nonce);
                    if (position != null && running) {
                        listener.onHostCursorPosition(position[0], position[1]);
                    }
                }
                catch (java.net.SocketTimeoutException expected) {
                    // Just the receive timeout expiring so the heartbeat stays on schedule
                }
                catch (Exception e) {
                    if (running) {
                        return; // Socket trouble we can't do anything about; degrade to estimates
                    }
                }
            }
        }
        catch (Exception e) {
            // Couldn't even open a socket; the feature simply stays dark
        }
    }
}

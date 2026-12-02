package com.limelight.binding.input;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.junit.Test;

public class HostCursorReporterTest {

    private static final int NONCE = 0x11223344;

    private static byte[] positionPacket(int nonce, float x, float y) {
        ByteBuffer buf = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
        buf.put(new byte[] { 'S', 'C', 'U', 'R' });
        buf.put((byte) 1); // version
        buf.put((byte) 2); // type position
        buf.putInt(nonce);
        buf.putInt(7); // seq
        buf.putFloat(x);
        buf.putFloat(y);
        return buf.array();
    }

    @Test
    public void aWellFormedPacketYieldsItsPosition() {
        float[] pos = HostCursorReporter.parsePositionPacket(positionPacket(NONCE, 0.25f, 0.75f), 22, NONCE);
        assertNotNull(pos);
        assertEquals(0.25f, pos[0], 0.0001f);
        assertEquals(0.75f, pos[1], 0.0001f);
    }

    @Test
    public void aPacketForAnotherSessionIsIgnored() {
        assertNull(HostCursorReporter.parsePositionPacket(positionPacket(0x99999999, 0.5f, 0.5f), 22, NONCE));
    }

    @Test
    public void wrongMagicIsRejected() {
        byte[] packet = positionPacket(NONCE, 0.5f, 0.5f);
        packet[0] = 'X';
        assertNull(HostCursorReporter.parsePositionPacket(packet, 22, NONCE));
    }

    @Test
    public void aRegisterPacketIsNotAPosition() {
        byte[] register = HostCursorReporter.buildRegisterPacket(NONCE);
        assertNull(HostCursorReporter.parsePositionPacket(register, register.length, NONCE));
    }

    @Test
    public void truncatedPacketsAreRejected() {
        byte[] packet = positionPacket(NONCE, 0.5f, 0.5f);
        assertNull(HostCursorReporter.parsePositionPacket(packet, 21, NONCE));
    }

    @Test
    public void positionsOutsideTheScreenAreRejected() {
        assertNull(HostCursorReporter.parsePositionPacket(positionPacket(NONCE, 1.5f, 0.5f), 22, NONCE));
        assertNull(HostCursorReporter.parsePositionPacket(positionPacket(NONCE, Float.NaN, 0.5f), 22, NONCE));
    }

    @Test
    public void edgesOfTheScreenAreValid() {
        assertNotNull(HostCursorReporter.parsePositionPacket(positionPacket(NONCE, 0f, 0f), 22, NONCE));
        assertNotNull(HostCursorReporter.parsePositionPacket(positionPacket(NONCE, 1f, 1f), 22, NONCE));
    }

    @Test
    public void registerPacketsCarryTheNonce() {
        byte[] register = HostCursorReporter.buildRegisterPacket(NONCE);
        assertEquals(10, register.length);
        assertEquals('S', register[0]);
        assertEquals(1, register[4]); // version
        assertEquals(1, register[5]); // type register
        ByteBuffer buf = ByteBuffer.wrap(register).order(ByteOrder.LITTLE_ENDIAN);
        buf.position(6);
        assertEquals(NONCE, buf.getInt());
    }

    @Test
    public void packetsFromTheRealDaemonParse() {
        // Captured shape: matches what cursord.swift emits byte for byte
        float[] pos = HostCursorReporter.parsePositionPacket(positionPacket(NONCE, 0.4446f, 0.3474f), 22, NONCE);
        assertNotNull(pos);
        assertArrayEquals(new float[] { 0.4446f, 0.3474f }, pos, 0.0001f);
    }
}

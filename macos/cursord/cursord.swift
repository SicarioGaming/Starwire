// cursord — reports the Mac's cursor position to streaming clients.
//
// Listens on UDP 47642 for registration packets. While any client is
// registered, polls the cursor at 120 Hz and unicasts normalized positions
// back. When no client is registered the process blocks in select() and
// does nothing at all. Position reads cost ~0.5 us; worst-case load while
// streaming is a few thousandths of one core.
//
// Wire format, all little-endian:
//   register:   "SCUR" u8 version u8 type=1 u32 nonce
//   position:   "SCUR" u8 version u8 type=2 u32 nonce u32 seq f32 x f32 y
// Positions are normalized 0-1 on the display containing the cursor,
// origin top-left, y down — the same space Android absolute mouse input uses.

import CoreGraphics
import Foundation

let listenPort: in_port_t = 47642
let protocolVersion: UInt8 = 1
let typeRegister: UInt8 = 1
let typePosition: UInt8 = 2
let pollIntervalUsec: useconds_t = 8333 // ~120 Hz
let clientStaleAfter: TimeInterval = 6.0

struct Client {
    var addr: sockaddr_in
    var nonce: UInt32
    var lastSeen: TimeInterval
    var seq: UInt32
}

func now() -> TimeInterval { CFAbsoluteTimeGetCurrent() }

func cursorPositionNormalized() -> (Float, Float)? {
    guard let pos = CGEvent(source: nil)?.location else { return nil }
    var display = CGDirectDisplayID()
    var count: UInt32 = 0
    let err = CGGetDisplaysWithPoint(pos, 1, &display, &count)
    if err != .success || count == 0 {
        display = CGMainDisplayID()
    }
    let bounds = CGDisplayBounds(display)
    guard bounds.width > 0, bounds.height > 0 else { return nil }
    let x = Float((pos.x - bounds.origin.x) / bounds.width)
    let y = Float((pos.y - bounds.origin.y) / bounds.height)
    return (min(max(x, 0), 1), min(max(y, 0), 1))
}

func buildPositionPacket(nonce: UInt32, seq: UInt32, x: Float, y: Float) -> [UInt8] {
    var out: [UInt8] = [83, 67, 85, 82] // "SCUR"
    out.append(protocolVersion)
    out.append(typePosition)
    for v in [nonce, seq] {
        var le = v.littleEndian
        withUnsafeBytes(of: &le) { out.append(contentsOf: $0) }
    }
    for v in [x, y] {
        var le = v.bitPattern.littleEndian
        withUnsafeBytes(of: &le) { out.append(contentsOf: $0) }
    }
    return out
}

func run() -> Int32 {
    let sock = socket(AF_INET, SOCK_DGRAM, 0)
    guard sock >= 0 else { perror("socket"); return 1 }

    var one: Int32 = 1
    setsockopt(sock, SOL_SOCKET, SO_REUSEADDR, &one, socklen_t(MemoryLayout<Int32>.size))

    var bindAddr = sockaddr_in()
    bindAddr.sin_family = sa_family_t(AF_INET)
    bindAddr.sin_port = listenPort.bigEndian
    bindAddr.sin_addr.s_addr = INADDR_ANY
    let bindResult = withUnsafePointer(to: &bindAddr) { ptr in
        ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
            bind(sock, sa, socklen_t(MemoryLayout<sockaddr_in>.size))
        }
    }
    guard bindResult == 0 else { perror("bind"); return 1 }

    var clients: [String: Client] = [:]
    var lastX: Float = -1, lastY: Float = -1

    while true {
        let active = clients.values.contains { now() - $0.lastSeen < clientStaleAfter }
        var tv = timeval(tv_sec: active ? 0 : 6, tv_usec: active ? Int32(pollIntervalUsec) : 0)
        var fds = fd_set()
        fdZero(&fds)
        fdSet(sock, &fds)
        let ready = select(sock + 1, &fds, nil, nil, &tv)

        if ready > 0 {
            // Drain every pending registration datagram.
            while true {
                var buf = [UInt8](repeating: 0, count: 64)
                var from = sockaddr_in()
                var fromLen = socklen_t(MemoryLayout<sockaddr_in>.size)
                let n = withUnsafeMutablePointer(to: &from) { ptr in
                    ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
                        recvfrom(sock, &buf, buf.count, MSG_DONTWAIT, sa, &fromLen)
                    }
                }
                if n < 10 { break }
                guard buf[0] == 83, buf[1] == 67, buf[2] == 85, buf[3] == 82,
                      buf[4] == protocolVersion, buf[5] == typeRegister else { continue }
                let nonce = UInt32(buf[6]) | UInt32(buf[7]) << 8 | UInt32(buf[8]) << 16 | UInt32(buf[9]) << 24
                var host = from.sin_addr
                let ip = withUnsafePointer(to: &host) { ptr -> String in
                    var cstr = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                    inet_ntop(AF_INET, ptr, &cstr, socklen_t(INET_ADDRSTRLEN))
                    return String(cString: cstr)
                }
                let key = "\(ip):\(Int(from.sin_port.bigEndian))"
                let isNew = clients[key] == nil
                clients[key] = Client(addr: from, nonce: nonce, lastSeen: now(), seq: clients[key]?.seq ?? 0)

                // A new client gets the position immediately even if nothing
                // has moved — that is what removes the first-move jump.
                if isNew, let (x, y) = cursorPositionNormalized() {
                    sendPosition(sock: sock, client: &clients[key]!, x: x, y: y)
                    lastX = x; lastY = y
                }
            }
        }

        // Expire stale clients.
        let t = now()
        clients = clients.filter { t - $0.value.lastSeen < clientStaleAfter }
        if clients.isEmpty { continue }

        // Poll and send on change.
        guard let (x, y) = cursorPositionNormalized() else { continue }
        if x == lastX, y == lastY { continue }
        lastX = x; lastY = y
        for key in clients.keys {
            sendPosition(sock: sock, client: &clients[key]!, x: x, y: y)
        }
    }
}

func sendPosition(sock: Int32, client: inout Client, x: Float, y: Float) {
    client.seq &+= 1
    let packet = buildPositionPacket(nonce: client.nonce, seq: client.seq, x: x, y: y)
    var addr = client.addr
    withUnsafePointer(to: &addr) { ptr in
        ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) { sa in
            packet.withUnsafeBytes { raw in
                _ = sendto(sock, raw.baseAddress, packet.count, 0, sa, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
    }
}

// fd_set helpers (Swift doesn't expose the macros)
func fdZero(_ set: inout fd_set) {
    set = fd_set()
}
func fdSet(_ fd: Int32, _ set: inout fd_set) {
    let idx = Int(fd) / 32
    let bit = Int32(1) << (Int32(fd) % 32)
    withUnsafeMutableBytes(of: &set) { raw in
        let words = raw.baseAddress!.assumingMemoryBound(to: Int32.self)
        words[idx] |= bit
    }
}

exit(run())

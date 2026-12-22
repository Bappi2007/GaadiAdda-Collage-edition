import crypto from "node:crypto";
import { verifyAccessToken } from "../utils/crypto.js";

const WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";

/**
 * Zero-dependency RFC 6455 WebSocket broadcast hub for critical gatekeeper sync hints.
 * Messages carry ONLY safe event type + reason + cursor (never UIDs, tokens, or PII).
 * Android clients respond to a push ping by executing an authenticated incremental delta sync.
 */
class SyncHub {
  constructor() {
    this.clients = new Set(); // { socket, campusId, accountId }
  }

  attach(server) {
    server.on("upgrade", (req, socket) => {
      try {
        const url = new URL(req.url ?? "/", "http://localhost");
        if (url.pathname !== "/ws/gate-sync") {
          socket.write("HTTP/1.1 404 Not Found\r\n\r\n");
          socket.destroy();
          return;
        }

        const authHeader = req.headers.authorization;
        const headerToken =
          typeof authHeader === "string" && authHeader.startsWith("Bearer ")
            ? authHeader.slice(7).trim()
            : null;
        const queryToken = url.searchParams.get("token");
        const token = headerToken || queryToken;
        const claims = verifyAccessToken(token);

        if (!claims || claims.role !== "GATEKEEPER") {
          socket.write("HTTP/1.1 401 Unauthorized\r\n\r\n");
          socket.destroy();
          return;
        }

        const key = req.headers["sec-websocket-key"];
        if (typeof key !== "string" || key.length === 0) {
          socket.write("HTTP/1.1 400 Bad Request\r\n\r\n");
          socket.destroy();
          return;
        }

        const accept = crypto
          .createHash("sha1")
          .update(key + WS_GUID)
          .digest("base64");

        socket.write(
          [
            "HTTP/1.1 101 Switching Protocols",
            "Upgrade: websocket",
            "Connection: Upgrade",
            `Sec-WebSocket-Accept: ${accept}`,
            "\r\n",
          ].join("\r\n")
        );

        const client = { socket, campusId: claims.campusId, accountId: claims.sub };
        this.clients.add(client);

        const cleanup = () => this.clients.delete(client);
        socket.on("close", cleanup);
        socket.on("error", cleanup);
        socket.on("data", (chunk) => {
          // Handle close frame (0x8) or ping frame (0x9)
          if (!chunk || chunk.length === 0) return;
          const opcode = chunk[0] & 0x0f;
          if (opcode === 0x08) {
            cleanup();
            socket.end();
          } else if (opcode === 0x09) {
            // Reply with pong (0x8A, empty payload)
            try {
              socket.write(Buffer.from([0x8a, 0x00]));
            } catch {
              cleanup();
            }
          }
        });

        // Send initial connected hint (no sensitive data)
        this.#sendFrame(client, {
          type: "connected",
          serverTime: new Date().toISOString(),
        });
      } catch {
        try {
          socket.destroy();
        } catch {
          // ignore
        }
      }
    });
  }

  #sendFrame(client, payloadObj) {
    const json = Buffer.from(JSON.stringify(payloadObj), "utf8");
    let header;
    if (json.length < 126) {
      header = Buffer.from([0x81, json.length]);
    } else if (json.length < 65536) {
      header = Buffer.alloc(4);
      header[0] = 0x81;
      header[1] = 126;
      header.writeUInt16BE(json.length, 2);
    } else {
      return; // Hints are always tiny JSON payloads
    }
    try {
      client.socket.write(Buffer.concat([header, json]));
    } catch {
      this.clients.delete(client);
    }
  }

  notifyCampus(campusId, reason = "RECORD_CHANGED", cursor = null) {
    if (!campusId || this.clients.size === 0) return;
    const msg = {
      type: "delta",
      reason,
      cursor: cursor !== null ? Number(cursor) : null,
      serverTime: new Date().toISOString(),
    };
    for (const client of this.clients) {
      if (client.campusId === campusId) {
        this.#sendFrame(client, msg);
      }
    }
  }

  closeAll() {
    for (const client of this.clients) {
      try {
        client.socket.end();
      } catch {
        // ignore
      }
    }
    this.clients.clear();
  }
}

export const syncHub = new SyncHub();

package com.amit.lgremote;

import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Minimal RFC6455 WebSocket client, just enough for LG SSAP.
 * Native-style handshake (no Origin header) is accepted by the TV's SSAP server.
 */
public class WsClient {
    private static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private final SecureRandom random = new SecureRandom();
    private Socket socket;
    private InputStream in;
    private OutputStream out;
    private boolean closed;
    private final String path;

    public WsClient(String host, int port, boolean secure, int connectTimeoutMs) throws IOException {
        this(host, port, secure, connectTimeoutMs, "/");
    }

    /** path matters for LG's pointer socket: /resources/&lt;id&gt;/netinput.pointer.sock */
    public WsClient(String host, int port, boolean secure, int connectTimeoutMs, String path) throws IOException {
        this.path = (path == null || path.length() == 0) ? "/" : path;
        try {
            if (secure) {
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(null, new TrustManager[]{new X509TrustManager() {
                    public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                    public void checkServerTrusted(X509Certificate[] chain, String authType) {}
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                }}, random);
                SSLSocketFactory factory = ctx.getSocketFactory();
                SSLSocket ssl = (SSLSocket) factory.createSocket();
                ssl.setUseClientMode(true);
                ssl.connect(new InetSocketAddress(host, port), connectTimeoutMs);
                ssl.startHandshake();
                socket = ssl;
            } else {
                socket = new Socket();
                socket.connect(new InetSocketAddress(host, port), connectTimeoutMs);
            }
            socket.setSoTimeout(connectTimeoutMs);
            in = new BufferedInputStream(socket.getInputStream());
            out = socket.getOutputStream();
            handshake(host, port, path);
        } catch (IOException e) {
            closeQuietly();
            throw e;
        } catch (Exception e) {
            closeQuietly();
            throw new IOException(e);
        }
    }

    public void setTimeout(int millis) throws IOException {
        if (socket != null && !socket.isClosed()) socket.setSoTimeout(millis);
    }

    private void handshake(String host, int port, String requestPath) throws IOException {
        byte[] keyBytes = new byte[16];
        random.nextBytes(keyBytes);
        String key = Base64.encodeToString(keyBytes, Base64.NO_WRAP);
        String req = "GET " + requestPath + " HTTP/1.1\r\n"
                + "Host: " + host + ":" + port + "\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + key + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n"
                + "\r\n";
        out.write(req.getBytes("UTF-8"));
        out.flush();

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int prev = 0;
        while (true) {
            int b = in.read();
            if (b < 0) throw new IOException("connection closed during handshake");
            buffer.write(b);
            if (prev == '\r' && b == '\n') {
                if (buffer.toString("ISO-8859-1").endsWith("\r\n\r\n")) break;
            }
            prev = b;
        }
        String headers = buffer.toString("ISO-8859-1");
        String firstLine = headers.split("\r\n", 2)[0];
        if (!firstLine.contains(" 101")) throw new IOException("handshake rejected: " + firstLine);
        String expected;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            expected = Base64.encodeToString(md.digest((key + GUID).getBytes("ASCII")), Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IOException(e);
        }
        String lower = headers.toLowerCase();
        if (!lower.contains("sec-websocket-accept: " + expected.toLowerCase())) {
            throw new IOException("invalid Sec-WebSocket-Accept");
        }
    }

    public synchronized void send(String text) throws IOException {
        try {
            sendFrame(0x1, text.getBytes("UTF-8"));
        } catch (IOException e) {
            closed = true;
            throw e;
        }
    }

    private synchronized void sendPong(byte[] data) throws IOException {
        sendFrame(0xA, data);
    }

    private void sendFrame(int opcode, byte[] payload) throws IOException {
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        frame.write(0x80 | opcode);
        int len = payload.length;
        if (len < 126) {
            frame.write(0x80 | len);
        } else if (len < 65536) {
            frame.write(0x80 | 126);
            frame.write((len >> 8) & 0xff);
            frame.write(len & 0xff);
        } else {
            frame.write(0x80 | 127);
            for (int i = 7; i >= 0; i--) frame.write((int) ((len >> (8 * i)) & 0xff));
        }
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        frame.write(mask, 0, 4);
        for (int i = 0; i < len; i++) frame.write(payload[i] ^ mask[i % 4]);
        out.write(frame.toByteArray());
        out.flush();
    }

    /** Blocking read of one complete text message. */
    public String receive() throws IOException {
        try {
            return receiveInternal();
        } catch (IOException e) {
            closed = true;
            throw e;
        }
    }

    private String receiveInternal() throws IOException {
        StringBuilder message = new StringBuilder();
        while (true) {
            int b1 = readByte();
            int b2 = readByte();
            boolean fin = (b1 & 0x80) != 0;
            int opcode = b1 & 0x0F;
            boolean masked = (b2 & 0x80) != 0;
            long len = b2 & 0x7F;
            if (len == 126) {
                len = ((long) readByte() << 8) | readByte();
            } else if (len == 127) {
                len = 0;
                for (int i = 0; i < 8; i++) len = (len << 8) | readByte();
            }
            if (len > 16 * 1024 * 1024) throw new IOException("frame too large: " + len);
            byte[] mask = masked ? readFully(4) : null;
            byte[] data = readFully((int) len);
            if (masked) {
                for (int i = 0; i < data.length; i++) data[i] ^= mask[i % 4];
            }
            if (opcode == 0x9) {
                sendPong(data);
                continue;
            }
            if (opcode == 0xA) continue;
            if (opcode == 0x8) throw new IOException("websocket closed by peer");
            if (opcode == 0x0 || opcode == 0x1 || opcode == 0x2) {
                message.append(new String(data, "UTF-8"));
                if (fin) return message.toString();
            }
        }
    }

    private int readByte() throws IOException {
        int b = in.read();
        if (b < 0) throw new IOException("unexpected end of stream");
        return b;
    }

    private byte[] readFully(int count) throws IOException {
        byte[] data = new byte[count];
        int offset = 0;
        while (offset < count) {
            int n = in.read(data, offset, count - offset);
            if (n < 0) throw new IOException("unexpected end of stream");
            offset += n;
        }
        return data;
    }

    public boolean isClosed() { return closed || socket == null || socket.isClosed(); }

    public void closeQuietly() {
        closed = true;
        try { if (socket != null) socket.close(); } catch (Exception ignored) {}
    }
}

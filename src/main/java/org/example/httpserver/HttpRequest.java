package org.example.httpserver;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class HttpRequest {
    public final String method;
    public final String url;
    public final String httpVersion;
    public final Map<String, List<String>> headers;
    public final byte[] body;
    private static final int MAX_BODY_SIZE = 30 * 1024 * 1024;

    public HttpRequest(String method, String url, String version, Map<String, List<String>> headers, byte[] body) {
        this.method = method;
        this.url = url;
        this.httpVersion = version;
        this.headers = headers;
        this.body = body;
    }

    public static HttpRequest parse(InputStream in) throws Exception {
        var buffer = new ByteArrayOutputStream();
        // Theo dõi 4 byte cuối để tìm CRLF CRLF, không sao chép cả header sau từng byte.
        int tail = 0;
        while (tail != 0x0d0a0d0a) {
            int b = in.read();
            if (b == -1 && buffer.size() == 0) return null;
            if (b == -1 || buffer.size() >= 65536) throw new IllegalArgumentException();
            buffer.write(b);
            tail = (tail << 8) | b;
        }
        String[] lines = buffer.toString(StandardCharsets.UTF_8).split("\r\n");
        if (lines.length == 0) throw new IllegalArgumentException();
        String[] first = lines[0].split(" ");
        if (first.length != 3 || !first[1].startsWith("/") || !first[2].matches("HTTP/1\\.[01]"))
            throw new IllegalArgumentException();

        var headers = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
        for (int i = 1; i < lines.length; i++) {
            int sep = lines[i].indexOf(':');
            if (sep <= 0) throw new IllegalArgumentException();
            headers.computeIfAbsent(lines[i].substring(0, sep).trim(), k -> new ArrayList<>())
                    .add(lines[i].substring(sep + 1).trim());
        }

        // Một request cần có độ dài rõ ràng để không đọc lẫn request kế trên Keep-Alive.
        List<String> lengths = headers.getOrDefault("Content-Length", List.of("0"));
        if (headers.containsKey("Transfer-Encoding") || lengths.size() != 1 || !lengths.getFirst().matches("[0-9]+"))
            throw new IllegalArgumentException();
        long length = Long.parseLong(lengths.getFirst());
        if (length > MAX_BODY_SIZE) throw new PayloadTooLargeException("Nội dung yêu cầu vượt quá 30 MB.");
        byte[] body = new byte[(int) length];
        try {
            new DataInputStream(in).readFully(body);
        } catch (EOFException e) {
            throw new IllegalArgumentException();
        }
        return new HttpRequest(first[0], first[1], first[2], headers, body);
    }

    public static class PayloadTooLargeException extends Exception {
        public PayloadTooLargeException(String message) { super(message); }
    }
}

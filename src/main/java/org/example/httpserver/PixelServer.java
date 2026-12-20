package org.example.httpserver;

import javax.net.ssl.*;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;

// Mỗi lần Start có listener, tập socket và pool riêng. Swing chỉ đọc trạng thái.
final class PixelServer implements AutoCloseable {
    private final Set<Socket> active = ConcurrentHashMap.newKeySet();
    private final List<Thread> listeners = new ArrayList<>();
    private final ExecutorService pool;
    private volatile ServerSocket http, https;

    PixelServer(int threads) {
        pool = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS,
                new SynchronousQueue<>(), Thread.ofPlatform().name("Pixel-worker-", 1).factory());
    }

    void start(int httpPort, int httpsPort) {
        try {
            http = new ServerSocket(httpPort);
            listen(http, "HTTP");
        } catch (IOException e) {
            System.err.println("[HTTP] Không thể mở cổng " + httpPort + ". Hãy kiểm tra cổng đang dùng.");
        }
        if (httpsPort == 0) return;
        try {
            SSLContext context = tlsContext();
            SSLServerSocket socket = (SSLServerSocket) context.getServerSocketFactory().createServerSocket(httpsPort);
            socket.setEnabledProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
            https = socket;
            listen(https, "HTTPS");
        } catch (TlsConfigException e) {
            System.err.println("[HTTPS] " + e.getMessage());
        } catch (java.net.BindException e) {
            System.err.println("[HTTPS] Không thể mở cổng " + httpsPort + ". Hãy kiểm tra cổng đang dùng.");
        } catch (Exception e) {
            System.err.println("[HTTPS] Không thể nạp PKCS12. Kiểm tra mật khẩu KEYSTORE_PASSWORD và chứng chỉ.");
        }
    }

    private static class TlsConfigException extends Exception {
        TlsConfigException(String message) { super(message); }
    }

    private static SSLContext tlsContext() throws Exception {
        String file = System.getenv("KEYSTORE_FILE");
        String secret = System.getenv("KEYSTORE_PASSWORD");
        if (file == null || file.isBlank() || !Files.isRegularFile(Path.of(file)))
            throw new TlsConfigException("Không tìm thấy chứng chỉ. Kiểm tra KEYSTORE_FILE.");
        if (secret == null || secret.isBlank())
            throw new TlsConfigException("Thiếu biến môi trường KEYSTORE_PASSWORD.");
        char[] password = secret.toCharArray();
        try (var input = Files.newInputStream(Path.of(file))) {
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(input, password);
            boolean hasKey = false;
            for (String alias : Collections.list(store.aliases())) {
                if (store.entryInstanceOf(alias, KeyStore.PrivateKeyEntry.class)) {
                    hasKey = true;
                    break;
                }
            }
            if (!hasKey) throw new TlsConfigException("PKCS12 không có khóa riêng và chứng chỉ máy chủ.");
            var factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            factory.init(store, password);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(factory.getKeyManagers(), null, null);
            return context;
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private void listen(ServerSocket server, String protocol) {
        System.out.printf("[%s] Đang nghe cổng %d%n", protocol, server.getLocalPort());
        listeners.add(Thread.ofPlatform().name(protocol + "-Accept").start(() -> {
            try (server) {
                while (!server.isClosed()) {
                    Socket socket = server.accept();
                    track(socket, protocol, true);
                    try {
                        pool.execute(() -> {
                            try {
                                new ClientHandler(socket).run();
                            } finally {
                                track(socket, protocol, false);
                            }
                        });
                    } catch (RejectedExecutionException e) {
                        // Không để socket xếp hàng vô hạn khi hết luồng xử lý.
                        closeSocket(socket);
                        track(socket, protocol, false);
                        System.err.println("Đã đạt giới hạn Max Threads.");
                    }
                }
            } catch (IOException e) {
                if (!stopping) System.err.println("[" + protocol + "] Đã dừng nhận kết nối do lỗi socket.");
            }
        }));
    }

    private volatile boolean stopping;

    private synchronized void track(Socket socket, String protocol, boolean connected) {
        boolean changed = connected ? active.add(socket) : active.remove(socket);
        if (changed) System.out.printf("[%s] %s %s:%d | TCP: %d%n", protocol,
                connected ? "Kết nối" : "Ngắt kết nối",
                socket.getInetAddress().getHostAddress(), socket.getPort(), active.size());
    }

    boolean stopping() { return stopping; }
    int connections() { return active.size(); }
    boolean httpOn() { return http != null && !http.isClosed(); }
    boolean httpsOn() { return https != null && !https.isClosed(); }
    boolean running() { return httpOn() || httpsOn(); }

    private static void closeSocket(java.io.Closeable socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException e) {
            System.err.println("Lỗi khi đóng socket.");
        }
    }

    @Override
    public void close() {
        stopping = true;
        closeSocket(http);
        closeSocket(https);
        // Đợi accept kết thúc để không bỏ sót socket vừa được nhận trong lúc Stop.
        boolean interrupted = false;
        for (Thread listener : listeners) {
            while (listener.isAlive()) {
                try {
                    listener.join();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        active.forEach(PixelServer::closeSocket);
        pool.shutdownNow();
        pool.close();
        if (interrupted) Thread.currentThread().interrupt();
        System.out.println("Đã đóng các kết nối và giải phóng Thread Pool.");
    }
}

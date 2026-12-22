package com.cfap.ministrytrack.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class VirusScannerTest {
    /** A minimal clamd stand-in: reads the INSTREAM framing and answers FOUND when the payload contains EICAR. */
    private static ServerSocket fakeClamd(boolean garbage) throws Exception {
        ServerSocket server = new ServerSocket(0);
        Thread t = new Thread(() -> {
            try (Socket s = server.accept()) {
                DataInputStream in = new DataInputStream(s.getInputStream());
                byte[] cmd = new byte[10];
                in.readFully(cmd);
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                int len;
                while ((len = in.readInt()) > 0) { byte[] b = new byte[len]; in.readFully(b); body.write(b); }
                String reply = garbage ? "???" : body.toString(StandardCharsets.US_ASCII).contains("EICAR") ? "stream: Eicar-Test-Signature FOUND" : "stream: OK";
                s.getOutputStream().write((reply + "\0").getBytes(StandardCharsets.US_ASCII));
            } catch (Exception ignored) { }
        });
        t.setDaemon(true);
        t.start();
        return server;
    }

    private static ByteArrayInputStream bytes(String s) { return new ByteArrayInputStream(s.getBytes(StandardCharsets.US_ASCII)); }

    @Test
    void cleanFilesPassAndInfectedFilesAreRejected() throws Exception {
        try (ServerSocket ok = fakeClamd(false)) {
            new VirusScanner(true, "127.0.0.1", ok.getLocalPort(), 3000).check(bytes("hello"), "a.txt");
        }
        try (ServerSocket bad = fakeClamd(false)) {
            assertThatThrownBy(() -> new VirusScanner(true, "127.0.0.1", bad.getLocalPort(), 3000).check(bytes("X5O!P%@AP EICAR-STANDARD"), "virus.txt"))
                    .isInstanceOf(ApiException.class).hasMessageContaining("virus");
        }
    }

    @Test
    void failsClosedWhenTheScannerIsUnreachableOrAnswersNonsense() throws Exception {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0)) { closedPort = s.getLocalPort(); }
        assertThatThrownBy(() -> new VirusScanner(true, "127.0.0.1", closedPort, 1000).check(bytes("x"), "a.txt")).isInstanceOf(ApiException.class);
        try (ServerSocket weird = fakeClamd(true)) {
            assertThatThrownBy(() -> new VirusScanner(true, "127.0.0.1", weird.getLocalPort(), 3000).check(bytes("x"), "a.txt")).isInstanceOf(ApiException.class);
        }
    }

    @Test
    void doesNothingWhenDisabled() {
        assertThat(new VirusScanner(false, "nowhere", 1, 100).enabled()).isFalse();
        new VirusScanner(false, "nowhere", 1, 100).check(bytes("x"), "a.txt");
    }
}

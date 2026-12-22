package com.cfap.ministrytrack.documents;

import com.cfap.ministrytrack.common.exception.ApiException;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Scans every upload with ClamAV (clamd INSTREAM protocol) before it is stored. When scanning is enabled the check fails closed:
 * if the scanner cannot be reached the upload is refused, never accepted unscanned.
 */
@Component
public class VirusScanner {
    private static final Logger log = LoggerFactory.getLogger(VirusScanner.class);
    private final boolean enabled;
    private final String host;
    private final int port;
    private final int timeoutMs;

    public VirusScanner(@Value("${cfap.scan.enabled:false}") boolean enabled, @Value("${cfap.scan.host:clamav}") String host,
                        @Value("${cfap.scan.port:3310}") int port, @Value("${cfap.scan.timeout-ms:20000}") int timeoutMs) {
        this.enabled = enabled; this.host = host; this.port = port; this.timeoutMs = timeoutMs;
    }

    public boolean enabled() { return enabled; }

    public void check(InputStream content, String fileName) {
        if (!enabled) return;
        String reply;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), timeoutMs);
            s.setSoTimeout(timeoutMs);
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
            byte[] buf = new byte[8192];
            int n;
            while ((n = content.read(buf)) > 0) {
                out.writeInt(n);
                out.write(buf, 0, n);
            }
            out.writeInt(0);
            out.flush();
            reply = new String(s.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).replace("\0", "").trim();
        } catch (IOException e) {
            log.error("Virus scanner unavailable: {}", e.toString());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SCANNER_UNAVAILABLE", "Files cannot be checked for viruses right now. Please try again later.");
        }
        if (reply.endsWith("FOUND")) {
            log.warn("Upload '{}' rejected by the virus scanner: {}", fileName, reply);
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "VIRUS_DETECTED", "This file was rejected because it may contain a virus.");
        }
        if (!reply.endsWith("OK")) {
            log.error("Unexpected scanner reply: {}", reply);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SCANNER_UNAVAILABLE", "Files cannot be checked for viruses right now. Please try again later.");
        }
    }
}

package com.projectx.people.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.springframework.web.multipart.MultipartFile;

/**
 * Real server-side image validation for profile-photo uploads - never trusts the client's
 * declared Content-Type. Two layers:
 * <ol>
 *   <li>Magic-byte sniffing against an allowlist of exactly three signatures (JPEG/PNG/WebP).
 *       This is an allowlist, not a denylist, so SVG and every other script-capable format is
 *       rejected by construction, not by name.</li>
 *   <li>For JPEG/PNG, a full decode via {@link ImageIO} (built into the JDK, no new dependency)
 *       to catch truncated/malformed/polyglot files that merely start with the right bytes.
 *       The JDK's ImageIO has no built-in WebP reader, so WebP relies on the magic-byte/RIFF
 *       structure check alone - adding a WebP decode dependency was judged not worth a new
 *       third-party imaging library for this.</li>
 * </ol>
 */
public final class PhotoValidator {

    /** 3MB cap, per the brief. */
    public static final int MAX_BYTES = 3 * 1024 * 1024;

    private PhotoValidator() {
    }

    public record ValidatedPhoto(byte[] data, String contentType) {
    }

    public static ValidatedPhoto validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("No file was uploaded");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("Photo must be 3MB or smaller");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not read the uploaded file");
        }
        if (bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("Photo must be 3MB or smaller");
        }
        String contentType = sniff(bytes);
        if (contentType == null) {
            throw new IllegalArgumentException("Only JPEG, PNG, or WebP images are allowed");
        }
        if (!contentType.equals("image/webp")) {
            if (!decodesAsRasterImage(bytes)) {
                throw new IllegalArgumentException("File is not a valid image");
            }
        }
        return new ValidatedPhoto(bytes, contentType);
    }

    private static boolean decodesAsRasterImage(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            return image != null && image.getWidth() > 0 && image.getHeight() > 0;
        } catch (IOException e) {
            return false;
        }
    }

    private static String sniff(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && (b[4] & 0xFF) == 0x0D && (b[5] & 0xFF) == 0x0A && (b[6] & 0xFF) == 0x1A && (b[7] & 0xFF) == 0x0A) {
            return "image/png";
        }
        if (b.length >= 16 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            String fourCc = new String(b, 12, 4, StandardCharsets.US_ASCII);
            if (fourCc.equals("VP8 ") || fourCc.equals("VP8L") || fourCc.equals("VP8X")) {
                return "image/webp";
            }
        }
        return null;
    }
}

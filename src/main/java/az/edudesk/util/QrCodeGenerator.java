package az.edudesk.util;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Zero-dependency ISO/IEC 18004 QR Code encoder (Version 2-M and Version 3-M, Byte mode)
 * producing standard scannable PNG images for student QR ID badges.
 */
public final class QrCodeGenerator {

    private static final int MIN_SIZE_PX = 64;
    private static final int MAX_SIZE_PX = 1024;
    private static final int QUIET_ZONE_MODULES = 2;
    private static final int GF_POLY = 0x11D;

    // EC Level M format indicator bits = 00, mask 0 = 000 -> BCH(15,5) XOR 0x5412 = 0x5412
    private static final int FORMAT_INFO_M_MASK0 = 0x5412;

    private QrCodeGenerator() {
    }

    /**
     * Encodes a UTF-8 payload (up to 42 bytes) into a standard QR Code boolean matrix (true = dark module).
     */
    public static boolean[][] encodeMatrix(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("QR payload must not be blank");
        }
        byte[] utf8 = payload.trim().getBytes(StandardCharsets.UTF_8);
        if (utf8.length > 42) {
            throw new IllegalArgumentException("Payload exceeds 42-byte limit for V3-M QR badge: " + utf8.length);
        }

        int version = utf8.length <= 26 ? 2 : 3;
        int size = version == 2 ? 25 : 29;
        int dataCodewords = version == 2 ? 28 : 44;
        int ecCodewords = version == 2 ? 16 : 26;
        int alignmentCenter = version == 2 ? 18 : 22;

        byte[] data = encodeByteModeData(utf8, dataCodewords);
        byte[] ec = computeReedSolomonEc(data, ecCodewords);
        byte[] allCodewords = new byte[data.length + ec.length];
        System.arraycopy(data, 0, allCodewords, 0, data.length);
        System.arraycopy(ec, 0, allCodewords, data.length, ec.length);

        boolean[][] modules = new boolean[size][size];
        boolean[][] isFunction = new boolean[size][size];

        drawFinderPattern(modules, isFunction, 0, 0);
        drawFinderPattern(modules, isFunction, size - 7, 0);
        drawFinderPattern(modules, isFunction, 0, size - 7);
        drawAlignmentPattern(modules, isFunction, alignmentCenter, alignmentCenter);
        drawTimingPatterns(modules, isFunction, size);
        reserveFormatAreas(modules, isFunction, size, version);

        placeDataBits(modules, isFunction, allCodewords, size);
        applyMask0(modules, isFunction, size);
        writeFormatInfo(modules, size, FORMAT_INFO_M_MASK0);

        return modules;
    }

    public static byte[] generatePngBytes(String payload, int sizePx) {
        if (sizePx < MIN_SIZE_PX || sizePx > MAX_SIZE_PX) {
            throw new IllegalArgumentException("sizePx must be between " + MIN_SIZE_PX + " and " + MAX_SIZE_PX);
        }
        boolean[][] matrix = encodeMatrix(payload);
        int dim = matrix.length;
        int totalModules = dim + QUIET_ZONE_MODULES * 2;
        int scale = Math.max(1, sizePx / totalModules);
        int imgSize = totalModules * scale;

        BufferedImage image = new BufferedImage(imgSize, imgSize, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, imgSize, imgSize);
            g.setColor(Color.BLACK);
            for (int y = 0; y < dim; y++) {
                for (int x = 0; x < dim; x++) {
                    if (matrix[y][x]) {
                        g.fillRect((x + QUIET_ZONE_MODULES) * scale, (y + QUIET_ZONE_MODULES) * scale, scale, scale);
                    }
                }
            }
        } finally {
            g.dispose();
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "PNG", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode QR PNG bytes", e);
        }
    }

    public static Path savePng(String payload, int sizePx, Path outputPath) throws IOException {
        Objects.requireNonNull(outputPath, "outputPath must not be null");
        Path absolute = outputPath.toAbsolutePath();
        if (absolute.getParent() != null) {
            Files.createDirectories(absolute.getParent());
        }
        return Files.write(absolute, generatePngBytes(payload, sizePx));
    }

    static byte[] encodeByteModeData(byte[] utf8, int dataCodewords) {
        int totalBits = dataCodewords * 8;
        int[] bits = new int[totalBits];
        int bitPos = 0;

        // Mode indicator: Byte mode = 0100
        bitPos = appendBits(bits, bitPos, 0b0100, 4);
        // Character count indicator (8 bits for versions 1..9)
        bitPos = appendBits(bits, bitPos, utf8.length, 8);
        for (byte b : utf8) {
            bitPos = appendBits(bits, bitPos, b & 0xFF, 8);
        }
        // Terminator (up to 4 zero bits)
        int terminator = Math.min(4, totalBits - bitPos);
        bitPos += terminator;
        // Pad to byte boundary
        while (bitPos % 8 != 0) {
            bitPos++;
        }

        byte[] out = new byte[dataCodewords];
        int byteIndex = 0;
        for (int i = 0; i < bitPos; i += 8) {
            int val = 0;
            for (int j = 0; j < 8; j++) {
                val = (val << 1) | bits[i + j];
            }
            out[byteIndex++] = (byte) val;
        }
        // Pad codewords alternating 0xEC and 0x11
        int padIdx = 0;
        while (byteIndex < dataCodewords) {
            out[byteIndex++] = (byte) (padIdx % 2 == 0 ? 0xEC : 0x11);
            padIdx++;
        }
        return out;
    }

    static byte[] computeReedSolomonEc(byte[] data, int ecCount) {
        int[] generator = buildGeneratorPolynomial(ecCount);
        int[] remainder = new int[ecCount];
        for (byte b : data) {
            int factor = (b & 0xFF) ^ remainder[0];
            System.arraycopy(remainder, 1, remainder, 0, ecCount - 1);
            remainder[ecCount - 1] = 0;
            for (int i = 0; i < ecCount; i++) {
                remainder[i] ^= gfMultiply(generator[i], factor);
            }
        }
        byte[] ec = new byte[ecCount];
        for (int i = 0; i < ecCount; i++) {
            ec[i] = (byte) remainder[i];
        }
        return ec;
    }

    private static int[] buildGeneratorPolynomial(int degree) {
        int[] poly = new int[degree];
        poly[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                poly[j] = gfMultiply(poly[j], root);
                if (j + 1 < degree) {
                    poly[j] ^= poly[j + 1];
                }
            }
            root = gfMultiply(root, 0x02);
        }
        return poly;
    }

    private static int gfMultiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * GF_POLY);
            z ^= ((y >>> i) & 1) * x;
        }
        return z & 0xFF;
    }

    private static int appendBits(int[] bits, int pos, int value, int length) {
        for (int i = length - 1; i >= 0; i--) {
            bits[pos++] = (value >>> i) & 1;
        }
        return pos;
    }

    private static void drawFinderPattern(boolean[][] modules, boolean[][] isFunction, int left, int top) {
        int size = modules.length;
        for (int dy = -1; dy <= 7; dy++) {
            for (int dx = -1; dx <= 7; dx++) {
                int x = left + dx;
                int y = top + dy;
                if (x < 0 || y < 0 || x >= size || y >= size) {
                    continue;
                }
                boolean dark = dx >= 0 && dx <= 6 && dy >= 0 && dy <= 6 && (
                        dx == 0 || dx == 6 || dy == 0 || dy == 6 || (dx >= 2 && dx <= 4 && dy >= 2 && dy <= 4)
                );
                modules[y][x] = dark;
                isFunction[y][x] = true;
            }
        }
    }

    private static void drawAlignmentPattern(boolean[][] modules, boolean[][] isFunction, int cx, int cy) {
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int dist = Math.max(Math.abs(dx), Math.abs(dy));
                modules[cy + dy][cx + dx] = (dist != 1);
                isFunction[cy + dy][cx + dx] = true;
            }
        }
    }

    private static void drawTimingPatterns(boolean[][] modules, boolean[][] isFunction, int size) {
        for (int i = 8; i < size - 8; i++) {
            boolean dark = (i % 2 == 0);
            modules[6][i] = dark;
            isFunction[6][i] = true;
            modules[i][6] = dark;
            isFunction[i][6] = true;
        }
    }

    private static void reserveFormatAreas(boolean[][] modules, boolean[][] isFunction, int size, int version) {
        for (int i = 0; i <= 8; i++) {
            if (i != 6) {
                isFunction[8][i] = true;
                isFunction[i][8] = true;
            }
        }
        for (int i = 0; i < 8; i++) {
            isFunction[8][size - 1 - i] = true;
            isFunction[size - 1 - i][8] = true;
        }
        // Mandatory dark module
        modules[4 * version + 9][8] = true;
        isFunction[4 * version + 9][8] = true;
    }

    private static void placeDataBits(boolean[][] modules, boolean[][] isFunction, byte[] codewords, int size) {
        int bitIdx = 0;
        int totalBits = codewords.length * 8;
        boolean upward = true;

        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) {
                right = 5;
            }
            for (int step = 0; step < size; step++) {
                int y = upward ? (size - 1 - step) : step;
                for (int colOffset = 0; colOffset < 2; colOffset++) {
                    int x = right - colOffset;
                    if (!isFunction[y][x]) {
                        boolean dark = false;
                        if (bitIdx < totalBits) {
                            dark = (((codewords[bitIdx >>> 3] & 0xFF) >>> (7 - (bitIdx & 7))) & 1) != 0;
                            bitIdx++;
                        }
                        modules[y][x] = dark;
                    }
                }
            }
            upward = !upward;
        }
    }

    private static void applyMask0(boolean[][] modules, boolean[][] isFunction, int size) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (!isFunction[y][x] && ((y + x) % 2 == 0)) {
                    modules[y][x] = !modules[y][x];
                }
            }
        }
    }

    private static void writeFormatInfo(boolean[][] modules, int size, int formatBits) {
        int[] topLeftRow = {0, 1, 2, 3, 4, 5, 7, 8, 8, 8, 8, 8, 8, 8, 8};
        int[] topLeftCol = {8, 8, 8, 8, 8, 8, 8, 8, 7, 5, 4, 3, 2, 1, 0};

        for (int i = 0; i < 15; i++) {
            boolean dark = ((formatBits >>> i) & 1) != 0;
            modules[topLeftRow[i]][topLeftCol[i]] = dark;
            if (i < 8) {
                modules[8][size - 1 - i] = dark;
            } else {
                modules[size - 15 + i][8] = dark;
            }
        }
    }
}

package az.edudesk.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QrCodeGeneratorTest {

    @Test
    void encodesVersion2AndVersion3QrMatricesWithValidFinderAndTimingPatterns() {
        boolean[][] v2 = QrCodeGenerator.encodeMatrix("ED-STU-00001001");
        assertEquals(25, v2.length);
        // Top-left finder corners and center must be dark, separator must be light
        assertTrue(v2[0][0]);
        assertTrue(v2[3][3]);
        assertFalse(v2[7][0]);
        // Mandatory dark module at (row=17, col=8) for Version 2
        assertTrue(v2[17][8]);
        // Timing pattern alternates on row 6
        assertTrue(v2[6][8]);
        assertFalse(v2[6][9]);

        boolean[][] v3 = QrCodeGenerator.encodeMatrix("ED-STU-00001001-EXTENDED-BADGE-TOKEN");
        assertEquals(29, v3.length);
        assertTrue(v3[21][8]);
    }

    @Test
    void generatesValidPngBytesAndExportsToFile(@TempDir Path tempDir) throws Exception {
        byte[] png = QrCodeGenerator.generatePngBytes("ED-STU-00001001", 240);
        assertTrue(png.length > 100);
        assertEquals((byte) 0x89, png[0]);
        assertEquals((byte) 0x50, png[1]);
        assertEquals((byte) 0x4E, png[2]);
        assertEquals((byte) 0x47, png[3]);

        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(img.getWidth(), img.getHeight());
        assertTrue(img.getWidth() >= 150);

        Path saved = QrCodeGenerator.savePng("ED-STU-99887766", 200, tempDir.resolve("badges/student_qr.png"));
        assertTrue(Files.exists(saved));
        assertTrue(Files.size(saved) > 100);
    }

    @Test
    void rejectsBlankPayloadOversizedPayloadOrInvalidSize() {
        assertThrows(IllegalArgumentException.class, () -> QrCodeGenerator.generatePngBytes("  ", 200));
        assertThrows(IllegalArgumentException.class, () -> QrCodeGenerator.generatePngBytes("ED-STU-1", 32));
        assertThrows(IllegalArgumentException.class, () -> QrCodeGenerator.encodeMatrix("X".repeat(45)));
    }
}

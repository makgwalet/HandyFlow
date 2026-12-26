package za.co.handyflow.platform.warehousing.application.internal.documents;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.warehousing.application.internal.WhseZpl;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.warehousing.application.internal.documents.WhseSamples.*;

/** The barcodes are read back with ZXing, a separate implementation. */
class Code128Test {

    @Test
    @DisplayName("every printable character survives a scan")
    void readsBack() throws Exception {
        for (String s : new String[]{"WHI-00042", "PO-88164-P2", "!\"#$%&'()*+,-./0123456789:", "<=>?@ABCDEFGHIJKLMNOPQRS", "TUVWXYZ[\\]^_`abcdefghijkl", "mnopqrstuvwxyz{|}~"}) {
            Result r = new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(ImageIO.read(new ByteArrayInputStream(Code128.png(s)))))));
            assertEquals(BarcodeFormat.CODE_128, r.getBarcodeFormat());
            assertEquals(s, r.getText());
        }
    }

    @Test
    @DisplayName("text too long to scan gets no barcode instead of an unreadable one")
    void tooLong() {
        assertNull(Code128.dataUri("A".repeat(60), 90));
        assertNull(Code128.dataUri("", 90));
        assertNotNull(Code128.dataUri("A".repeat(34), 90));
        assertTrue(Code128.widthMm("A".repeat(34), 90) <= 90);
    }

    @Test
    @DisplayName("the PDF label and the ZPL label carry the same barcode")
    void sameAsZpl() {
        String ref = "PO/88~164 éé long reference that is cut";
        String code = WhseDocuments.labelCode(label(ref, "1 Road", PLAIN));
        String zpl = WhseZpl.shipping(WhseZpl.size(null, null, null, 100, 150), "Hotel", "1 Road", ref, 2, 4, "Foods", d("1"));
        assertTrue(zpl.contains(code), code);
    }
}

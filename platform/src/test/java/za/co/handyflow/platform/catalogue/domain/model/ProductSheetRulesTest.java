package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.catalogue.domain.model.ProductSheetRules.Attr;

class ProductSheetRulesTest {
    private static byte[] bytes(int... b) { byte[] out = new byte[b.length]; for (int i = 0; i < b.length; i++) out[i] = (byte) b[i]; return out; }

    @Test
    void onlyRealPngAndJpegPicturesArePrinted() {
        assertThat(ProductSheetRules.imageDataUri(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A))).startsWith("data:image/png;base64,");
        assertThat(ProductSheetRules.imageDataUri(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0, 0, 0))).startsWith("data:image/jpeg;base64,");
        assertThat(ProductSheetRules.imageDataUri(bytes('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'))).isNull();
        assertThat(ProductSheetRules.imageDataUri(bytes('<', 's', 'v', 'g', ' ', ' ', ' ', ' '))).isNull();
        assertThat(ProductSheetRules.imageDataUri(null)).isNull();
        assertThat(ProductSheetRules.imageDataUri(bytes(0x89, 'P', 'N'))).isNull();
    }

    @Test
    void aTooLargePictureIsLeftOut() {
        byte[] big = new byte[ProductSheetRules.MAX_IMAGE_BYTES + 1];
        big[0] = (byte) 0x89; big[1] = 'P'; big[2] = 'N'; big[3] = 'G';
        assertThat(ProductSheetRules.imageDataUri(big)).isNull();
    }

    @Test
    void attributeRowsDropBlanksAndReadYesNo() {
        var rows = ProductSheetRules.attributeRows(List.of(new Attr("Colour", "TEXT", " Red "), new Attr("Waterproof", "BOOLEAN", "true"),
                new Attr("Heated", "BOOLEAN", "false"), new Attr("Notes", "TEXT", " "), new Attr("Weight", "NUMBER", null)));
        assertThat(rows.size()).isEqualTo(3);
        assertThat(rows.get(0).value()).isEqualTo("Red");
        assertThat(rows.get(1).value()).isEqualTo("Yes");
        assertThat(rows.get(2).value()).isEqualTo("No");
    }

    @Test
    void packagePartsReadSimply() {
        assertThat(ProductSheetRules.partText(new BigDecimal("12.000"), "Bolt")).isEqualTo("12 x Bolt");
        assertThat(ProductSheetRules.partText(new BigDecimal("1.5"), "Cable (m)")).isEqualTo("1.5 x Cable (m)");
        assertThat(ProductSheetRules.partText(null, "Manual")).isEqualTo("1 x Manual");
    }
}

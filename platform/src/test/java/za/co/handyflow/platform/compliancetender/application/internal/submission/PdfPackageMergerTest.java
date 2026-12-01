package za.co.handyflow.platform.compliancetender.application.internal.submission;

import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PdfPackageMerger.Input;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PdfPackageMerger.Limits;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PdfPackageMerger.Options;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PDF merging with Apache PDFBox 3 (ADR-005 decision 4). The PDFs are generated here with PDFBox, so no
 * sample files are needed; real tender PDFs (scans, odd producers, signed files) are the part this cannot
 * cover and are still to be tried. Not run when written: the first Maven run is the check.
 */
class PdfPackageMergerTest {

    private static byte[] plainPdf(int pages) { return PdfTestFiles.plain(pages); }

    private static byte[] image(String format, int w, int h) throws Exception {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    // ── inspect ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("a normal PDF inspects as OK with its page count")
    void inspectOk() {
        PdfPackageMerger.Inspection i = PdfPackageMerger.inspect(plainPdf(3));
        assertThat(i.health()).isEqualTo(PdfHealth.OK);
        assertThat(i.pages()).isEqualTo(3);
    }

    @Test
    @DisplayName("a PDF with a user password inspects as ENCRYPTED")
    void inspectEncrypted() {
        assertThat(PdfPackageMerger.inspect(PdfTestFiles.userPassword(2)).health()).isEqualTo(PdfHealth.ENCRYPTED);
    }

    @Test
    @DisplayName("an owner-password PDF that allows assembly is OK; one that forbids it is ENCRYPTED")
    void inspectOwnerOnly() {
        assertThat(PdfPackageMerger.inspect(PdfTestFiles.ownerOnly(2, true)).health()).isEqualTo(PdfHealth.OK);
        assertThat(PdfPackageMerger.inspect(PdfTestFiles.ownerOnly(2, false)).health()).isEqualTo(PdfHealth.ENCRYPTED);
    }

    @Test
    @DisplayName("bytes that are not a PDF inspect as UNREADABLE and do not throw")
    void inspectGarbage() {
        assertThat(PdfPackageMerger.inspect("this is not a pdf".getBytes(StandardCharsets.UTF_8)).health()).isEqualTo(PdfHealth.UNREADABLE);
    }

    @Test
    @DisplayName("an empty or null file inspects as UNREADABLE")
    void inspectEmpty() {
        assertThat(PdfPackageMerger.inspect(new byte[0]).health()).isEqualTo(PdfHealth.UNREADABLE);
        assertThat(PdfPackageMerger.inspect(null).health()).isEqualTo(PdfHealth.UNREADABLE);
    }

    @Test
    @DisplayName("a truncated PDF inspects as UNREADABLE and does not throw")
    void inspectTruncated() {
        byte[] whole = plainPdf(2);
        assertThat(PdfPackageMerger.inspect(Arrays.copyOf(whole, whole.length / 3)).health()).isEqualTo(PdfHealth.UNREADABLE);
    }

    @Test
    @DisplayName("a PDF with no pages inspects as UNREADABLE")
    void inspectNoPages() {
        assertThat(PdfPackageMerger.inspect(PdfTestFiles.noPages()).health()).isEqualTo(PdfHealth.UNREADABLE);
    }

    @Test
    @DisplayName("a file over the size limit, or with too many pages, inspects as UNREADABLE")
    void inspectOversized() {
        byte[] pdf = plainPdf(5);
        assertThat(PdfPackageMerger.inspect(pdf, new Limits(100, 10, 100, 1_000_000)).health()).isEqualTo(PdfHealth.UNREADABLE);
        assertThat(PdfPackageMerger.inspect(pdf, new Limits(10_000_000, 4, 100, 1_000_000)).health()).isEqualTo(PdfHealth.UNREADABLE);
    }

    // ── merge ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("merge keeps order and adds the pages up")
    void mergeOrderAndPages() {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(List.of(
                new Input("a.pdf", plainPdf(2)), new Input("b.pdf", plainPdf(3)), new Input("c.PDF", plainPdf(1))));
        assertThat(merged.pages()).isEqualTo(6);
        assertThat(merged.pagesPerInput()).isEqualTo(List.of(2, 3, 1));
        assertThat(PdfPackageMerger.inspect(merged.pdf()).pages()).isEqualTo(6);
    }

    @Test
    @DisplayName("the text of each input lands in the order the inputs were given")
    void mergeKeepsContentOrder() {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(List.of(
                new Input("a.pdf", plainPdf(1)), new Input("b.pdf", plainPdf(2))));
        assertThat(PdfTestFiles.text(merged.pdf(), 1)).contains("Page 1");
        assertThat(PdfTestFiles.text(merged.pdf(), 2)).contains("Page 1");
        assertThat(PdfTestFiles.text(merged.pdf(), 3)).contains("Page 2");
    }

    @Test
    @DisplayName("mixed page sizes are kept exactly: A4, A3, Letter and a landscape page")
    void mergeMixedPageSizes() {
        byte[] a4 = PdfTestFiles.sized(1, PDRectangle.A4, 0);
        byte[] a3 = PdfTestFiles.sized(1, PDRectangle.A3, 0);
        byte[] mixed = PdfTestFiles.mixed(PDRectangle.LETTER, new PDRectangle(842, 595));
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(List.of(
                new Input("a4.pdf", a4), new Input("a3.pdf", a3), new Input("mixed.pdf", mixed)));
        assertThat(merged.pages()).isEqualTo(4);
        assertThat(PdfTestFiles.pageSize(merged.pdf(), 1).getWidth()).isEqualTo(PDRectangle.A4.getWidth());
        assertThat(PdfTestFiles.pageSize(merged.pdf(), 2).getHeight()).isEqualTo(PDRectangle.A3.getHeight());
        assertThat(PdfTestFiles.pageSize(merged.pdf(), 3).getWidth()).isEqualTo(PDRectangle.LETTER.getWidth());
        assertThat(PdfTestFiles.pageSize(merged.pdf(), 4).getWidth()).isEqualTo(842f);
        assertThat(PdfTestFiles.pageSize(merged.pdf(), 4).getHeight()).isEqualTo(595f);
    }

    @Test
    @DisplayName("page rotation is kept")
    void mergeKeepsRotation() {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(List.of(
                new Input("upright.pdf", PdfTestFiles.sized(1, PDRectangle.A4, 0)),
                new Input("turned.pdf", PdfTestFiles.sized(1, PDRectangle.A4, 90))));
        assertThat(PdfTestFiles.rotation(merged.pdf(), 1)).isZero();
        assertThat(PdfTestFiles.rotation(merged.pdf(), 2)).isEqualTo(90);
    }

    @Test
    @DisplayName("an image becomes one A4 page between two PDFs, for both PNG and JPEG")
    void mergeImage() throws Exception {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(List.of(
                new Input("a.pdf", plainPdf(1)), new Input("scan.png", image("png", 400, 300)),
                new Input("photo.jpg", image("jpg", 300, 400)), new Input("b.pdf", plainPdf(1))));
        assertThat(merged.pagesPerInput()).isEqualTo(List.of(1, 1, 1, 1));
        assertThat(merged.pages()).isEqualTo(4);
        assertThat(PdfTestFiles.pageSize(merged.pdf(), 2).getWidth()).isEqualTo(PDRectangle.A4.getWidth());
    }

    @Test
    @DisplayName("a large package merges: 40 files of 25 pages")
    void mergeLargePackage() {
        byte[] file = plainPdf(25);
        List<Input> inputs = new ArrayList<>();
        for (int i = 0; i < 40; i++) inputs.add(new Input("f" + i + ".pdf", file));
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(inputs, new Options(false, true));
        assertThat(merged.pages()).isEqualTo(1000);
        assertThat(PdfPackageMerger.inspect(merged.pdf()).pages()).isEqualTo(1000);
    }

    @Test
    @DisplayName("page numbers run across the whole combined PDF, not per input")
    void pageNumbers() {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(
                List.of(new Input("a.pdf", plainPdf(2)), new Input("b.pdf", plainPdf(1))), new Options(true, false));
        assertThat(PdfTestFiles.text(merged.pdf(), 1)).contains("Page 1 of 3");
        assertThat(PdfTestFiles.text(merged.pdf(), 3)).contains("Page 3 of 3");
        assertThat(merged.pages()).isEqualTo(3);
    }

    @Test
    @DisplayName("page numbers are stamped on rotated pages too")
    void pageNumbersOnRotatedPages() {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(
                List.of(new Input("r90.pdf", PdfTestFiles.sized(1, PDRectangle.A4, 90)),
                        new Input("r180.pdf", PdfTestFiles.sized(1, PDRectangle.A4, 180)),
                        new Input("r270.pdf", PdfTestFiles.sized(1, PDRectangle.A4, 270))), new Options(true, false));
        for (int p = 1; p <= 3; p++) assertThat(PdfTestFiles.text(merged.pdf(), p)).contains("Page " + p + " of 3");
    }

    @Test
    @DisplayName("without the option no page numbers are added")
    void noPageNumbersByDefault() {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(List.of(new Input("a.pdf", plainPdf(1))));
        assertThat(PdfTestFiles.text(merged.pdf(), 1)).doesNotContain("Page 1 of");
    }

    @Test
    @DisplayName("compression keeps every page and is never larger than the uncompressed merge")
    void compressionKeepsPages() {
        List<Input> in = List.of(new Input("a.pdf", plainPdf(20)), new Input("b.pdf", plainPdf(20)));
        PdfPackageMerger.Merged plain = PdfPackageMerger.merge(in);
        PdfPackageMerger.Merged small = PdfPackageMerger.merge(in, new Options(false, true));
        assertThat(small.pages()).isEqualTo(40);
        assertThat(PdfPackageMerger.inspect(small.pdf()).pages()).isEqualTo(40);
        assertThat(small.pdf().length).isLessThanOrEqualTo(plain.pdf().length);
    }

    @Test
    @DisplayName("an owner-password input that allows assembly merges into an unencrypted file")
    void mergeOwnerOnlyAllowed() {
        PdfPackageMerger.Merged merged = PdfPackageMerger.merge(List.of(new Input("owner.pdf", PdfTestFiles.ownerOnly(2, true))));
        assertThat(merged.pages()).isEqualTo(2);
        assertThat(PdfTestFiles.text(merged.pdf(), 2)).contains("Page 2");
    }

    // ── refusals: each names the file ─────────────────────────────────────────

    @Test
    @DisplayName("a password-protected input fails the merge and names the file")
    void mergeEncryptedNamesFile() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("ok.pdf", plainPdf(1)), new Input("locked.pdf", PdfTestFiles.userPassword(1)))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("locked.pdf").hasMessageContaining("password");
    }

    @Test
    @DisplayName("an owner-password input that forbids assembly is refused and named")
    void mergeOwnerOnlyForbidden() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("restricted.pdf", PdfTestFiles.ownerOnly(1, false)))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("restricted.pdf");
    }

    @Test
    @DisplayName("a damaged input fails the merge with a PackageMergeException, not a library exception")
    void mergeDamaged() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("bad.pdf", "nope".getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("bad.pdf");
        byte[] whole = plainPdf(3);
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("cut.pdf", Arrays.copyOf(whole, whole.length / 2)))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("cut.pdf");
    }

    @Test
    @DisplayName("an empty file is refused and named")
    void mergeEmptyFile() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("empty.pdf", new byte[0]))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("empty.pdf").hasMessageContaining("empty");
    }

    @Test
    @DisplayName("a PDF with no pages is refused and named")
    void mergeNoPages() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("blank.pdf", PdfTestFiles.noPages()))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("blank.pdf");
    }

    @Test
    @DisplayName("nothing to merge is refused")
    void mergeNothing() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of())).isInstanceOf(PackageMergeException.class);
    }

    @Test
    @DisplayName("a file over the size limit is refused and named")
    void mergeOversizedFile() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("big.pdf", plainPdf(2))), Options.NONE, new Limits(100, 10, 100, 1_000_000)))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("big.pdf").hasMessageContaining("limit");
    }

    @Test
    @DisplayName("a PDF with too many pages, and a package with too many pages in total, are refused")
    void mergePageLimits() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("long.pdf", plainPdf(6))), Options.NONE, new Limits(10_000_000, 5, 100, 1_000_000)))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("long.pdf");
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("a.pdf", plainPdf(3)), new Input("b.pdf", plainPdf(3))),
                Options.NONE, new Limits(10_000_000, 5, 5, 1_000_000)))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("pages");
    }

    @Test
    @DisplayName("an image over the pixel limit is refused before it is decoded")
    void mergeOversizedImage() throws Exception {
        byte[] png = image("png", 400, 300);
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("huge.png", png)), Options.NONE, new Limits(10_000_000, 10, 100, 1000)))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("huge.png");
    }

    @Test
    @DisplayName("an image file that is not an image is refused and named")
    void mergeBrokenImage() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("fake.png", "not an image".getBytes(StandardCharsets.UTF_8)))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("fake.png");
    }

    @Test
    @DisplayName("a Word or Excel original is refused by the merger (it is kept by the caller instead)")
    void mergeRefusesOffice() {
        assertThatThrownBy(() -> PdfPackageMerger.merge(List.of(new Input("pricing.xlsx", new byte[]{1, 2, 3}))))
                .isInstanceOf(PackageMergeException.class).hasMessageContaining("pricing.xlsx");
    }
}

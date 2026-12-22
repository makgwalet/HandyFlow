package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HrPdfHtmlTest {

    @Test
    @DisplayName("Text from a person cannot add markup")
    void escapes() {
        assertThat(HrPdfHtml.esc("<b>A & B</b> \"q\" it's")).isEqualTo("&lt;b&gt;A &amp; B&lt;/b&gt; &quot;q&quot; it&#39;s");
        assertThat(HrPdfHtml.esc(null)).isEqualTo("");
        assertThat(HrPdfHtml.esc("plain")).isEqualTo("plain");
    }

    @Test
    @DisplayName("Line breaks are kept, after escaping")
    void lines() {
        assertThat(HrPdfHtml.escLines("a<\nb\r\nc")).isEqualTo("a&lt;<br/>b<br/>c");
    }

    @Test
    @DisplayName("A logo is embedded only when the bytes really are a PNG, JPEG or GIF")
    void logo() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 1, 2};
        byte[] jpg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1};
        byte[] gif = {'G', 'I', 'F', '8', 1};
        assertThat(HrPdfHtml.logoDataUri(png).startsWith("data:image/png;base64,")).isTrue();
        assertThat(HrPdfHtml.logoDataUri(jpg).startsWith("data:image/jpeg;base64,")).isTrue();
        assertThat(HrPdfHtml.logoDataUri(gif).startsWith("data:image/gif;base64,")).isTrue();
        assertThat(HrPdfHtml.logoDataUri(new byte[]{'<', 's', 'v', 'g', '>'})).isNull();
        assertThat(HrPdfHtml.logoDataUri(new byte[]{1, 2})).isNull();
        assertThat(HrPdfHtml.logoDataUri(null)).isNull();
        byte[] big = new byte[2_000_001];
        big[0] = (byte) 0x89; big[1] = 'P'; big[2] = 'N'; big[3] = 'G';
        assertThat(HrPdfHtml.logoDataUri(big)).isNull();
        byte[] justOk = new byte[2_000_000];
        justOk[0] = (byte) 0x89; justOk[1] = 'P'; justOk[2] = 'N'; justOk[3] = 'G';
        assertThat(HrPdfHtml.logoDataUri(justOk) != null).isTrue();
        assertThat(HrPdfHtml.logoDataUri(new byte[]{(byte) 0x89, 'P', 'X', 'G', 1})).isNull();
    }

    @Test
    @DisplayName("A company name in the page footer cannot break out of the style block or the string")
    void footerIsSafe() {
        String css = HrPdfHtml.cssString("A \"b\" \\ </style><script>x</script>\nnext");
        assertThat(css.contains("<")).isFalse();
        assertThat(css.contains(">")).isFalse();
        assertThat(css.contains("\n")).isFalse();
        assertThat(css).isEqualTo("A \\\"b\\\" \\\\ \\3C /style\\3E \\3C script\\3E x\\3C /script\\3E  next");
        String page = HrPdfHtml.page("Acme </style>", ".x { }", "<p>hi</p>");
        assertThat(page.indexOf("</style>") == page.lastIndexOf("</style>")).isTrue();
        assertThat(page.contains("counter(page)")).isTrue();
        assertThat(page.contains("<p>hi</p></body>")).isTrue();
    }

    @Test
    @DisplayName("A page puts the document's own style after the base style, so it can override it")
    void styleOrder() {
        String page = HrPdfHtml.page("f", ".mine { color: red; }", "");
        assertThat(page.indexOf("font-size: 10pt") < page.indexOf(".mine")).isTrue();
    }
}

package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.property.domain.model.LeaseSigningRules.*;

class LeaseSigningRulesTest {
    private static byte[] png(int w, int h, boolean draw) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        if (draw) { g.setColor(Color.BLACK); g.setStroke(new BasicStroke(4)); g.drawLine(10, h - 10, w - 10, 10); g.drawLine(10, 10, w - 10, h - 10); }
        g.dispose();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        ImageIO.write(img, "png", o);
        return o.toByteArray();
    }

    @Test void tokensAreRandomAndOnlyTheirHashIsComparable() {
        String a = newToken(), b = newToken();
        assertFalse(a.equals(b));
        assertEquals(tokenHash(a), tokenHash(a));
        assertFalse(tokenHash(a).equals(tokenHash(b)));
        assertFalse(tokenHash(a).contains(a));
        assertEquals(64, tokenHash(a).length());
    }

    @Test void otpIsSixDigitsAndBoundToTheSigner() {
        assertTrue(newOtp().matches("\\d{6}"));
        assertEquals(otpHash("123456", "s1", "pep"), otpHash("123456", "s1", "pep"));
        assertFalse(otpHash("123456", "s1", "pep").equals(otpHash("123456", "s2", "pep")));
        assertFalse(otpHash("123456", "s1", "pep").equals(otpHash("123457", "s1", "pep")));
    }

    @Test void otpLimits() {
        Instant now = Instant.parse("2026-12-20T10:00:00Z");
        assertNull(otpProblem("h", now.plusSeconds(60), 0, now));
        assertNotNull(otpProblem(null, null, 0, now));
        assertNotNull(otpProblem("h", now.plusSeconds(60), OTP_MAX_ATTEMPTS, now));
        assertNotNull(otpProblem("h", now.minusSeconds(1), 0, now));
    }

    @Test void aLinkWorksOnlyWhileInvitedAndNotExpired() {
        Instant now = Instant.parse("2026-12-20T10:00:00Z");
        assertNull(linkProblem("INVITED", now.plusSeconds(5), now));
        assertNotNull(linkProblem("INVITED", now.minusSeconds(5), now));
        assertNotNull(linkProblem("PENDING", now.plusSeconds(5), now));
        assertNotNull(linkProblem("SIGNED", now.plusSeconds(5), now));
    }

    @Test void aSignatureNeedsRealInk() throws Exception {
        assertNull(signatureProblem(png(400, 150, true)));
        assertNotNull(signatureProblem(png(400, 150, false)));          // blank box
        assertNotNull(signatureProblem(png(20, 10, true)));             // too small
        assertNotNull(signatureProblem(new byte[500]));                 // not a PNG
        assertNotNull(signatureProblem(null));
    }

    @Test void dataUrlDecoding() throws Exception {
        byte[] p = png(400, 150, true);
        String url = "data:image/png;base64," + Base64.getEncoder().encodeToString(p);
        assertTrue(java.util.Arrays.equals(p, decodePngDataUrl(url)));
        assertNull(decodePngDataUrl("data:image/jpeg;base64,AAAA"));
        assertNull(decodePngDataUrl("not a url"));
        assertNull(decodePngDataUrl("data:image/png;base64,@@@"));
    }

    @Test void landlordSignsFirstThenTenant() {
        assertEquals("LANDLORD", nextSigner(List.of(new String[]{"LANDLORD", "PENDING"}, new String[]{"TENANT", "PENDING"})));
        assertEquals("TENANT", nextSigner(List.of(new String[]{"LANDLORD", "SIGNED"}, new String[]{"TENANT", "INVITED"})));
        assertNull(nextSigner(List.of(new String[]{"LANDLORD", "SIGNED"}, new String[]{"TENANT", "SIGNED"})));
    }

    @Test void sameContentSameHash() {
        assertEquals(sha256(canonical("a", " b ")), sha256(canonical("a", "b")));
        assertFalse(sha256(canonical("a", "b")).equals(sha256(canonical("a", "c"))));
    }
}

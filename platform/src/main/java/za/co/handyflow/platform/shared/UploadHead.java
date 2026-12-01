package za.co.handyflow.platform.shared;

import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/** Reading the opening bytes of an upload for {@link FileSignatureRules}. Shared by every module that accepts uploads. */
public final class UploadHead {

    private UploadHead() {}

    public static byte[] of(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            byte[] buf = in.readNBytes(FileSignatureRules.HEAD_BYTES);
            return Arrays.copyOf(buf, buf.length);
        } catch (IOException e) {
            throw new HandyFlowException("The uploaded file could not be read.", HttpStatus.BAD_REQUEST, "FILE_UNREADABLE");
        }
    }
}

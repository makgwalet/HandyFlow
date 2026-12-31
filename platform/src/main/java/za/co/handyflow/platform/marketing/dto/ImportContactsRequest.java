package za.co.handyflow.platform.marketing.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * @param contacts    every row of the file, also the ones that look wrong: the result says what was left out
 * @param fileName    the file as the uploader called it; empty when the rows were pasted
 * @param declaration the declaration as it stood on the screen when the uploader ticked it. Required when a row asks for opt-in
 */
public record ImportContactsRequest(
        @NotEmpty List<ContactEntry> contacts,
                  String optInSource,   // IMPORT, FORM, MANUAL
        @Size(max = 255)  String fileName,
        @Size(max = 2000) String declaration
) {
    public record ContactEntry(
            @Email @NotBlank String email,
                               String name,
                               boolean emailOptedIn
    ) {}
}

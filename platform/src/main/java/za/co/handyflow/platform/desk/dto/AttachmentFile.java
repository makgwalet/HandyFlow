package za.co.handyflow.platform.desk.dto;

/** A stored file ready to send back. */
public record AttachmentFile(String fileName, String contentType, byte[] bytes) {}

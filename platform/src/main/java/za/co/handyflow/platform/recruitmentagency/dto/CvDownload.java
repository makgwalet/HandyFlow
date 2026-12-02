package za.co.handyflow.platform.recruitmentagency.dto;

/** A candidate's CV with the real file name and type, so the download is saved and labelled correctly. */
public record CvDownload(byte[] content, String fileName, String contentType) {}

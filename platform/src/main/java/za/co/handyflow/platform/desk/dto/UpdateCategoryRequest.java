package za.co.handyflow.platform.desk.dto;

public record UpdateCategoryRequest(String name, String description, String color, int sortOrder, Boolean active) {}

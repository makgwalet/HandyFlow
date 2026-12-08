package za.co.handyflow.platform.fleet.application.internal;

import java.util.UUID;

/**
 * Where an alert should take the reader. The web app has one route, /fleet/:section, so a record is opened with ?id=.
 * Section ids must match the ones in the web app's navigation (workshop, not work-orders; tyres holds batteries too).
 */
public final class FleetLinks {
    private FleetLinks() {}

    public static String vehicle(UUID id)    { return "/fleet/vehicles?id=" + id; }
    public static String driver(UUID id)     { return "/fleet/drivers?id=" + id; }
    public static String fine(UUID id)       { return "/fleet/fines?id=" + id; }
    public static String inspection(UUID id) { return "/fleet/inspections?id=" + id; }
    public static String workOrder(UUID id)  { return "/fleet/workshop?id=" + id; }
    public static String accidents()         { return "/fleet/accidents"; }
    public static String tyres()             { return "/fleet/tyres"; }
    public static String batteries()         { return "/fleet/tyres"; }
    public static String trips()             { return "/fleet/trips"; }
    public static String defects()           { return "/fleet/defects"; }
}

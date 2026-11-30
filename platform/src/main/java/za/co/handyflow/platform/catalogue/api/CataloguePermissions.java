package za.co.handyflow.platform.catalogue.api;

/**
 * The catalogue roles that may open the catalogue and read items. Anyone who holds any catalogue permission can see what they
 * are working on: an approver sees the item they approve, a unit administrator sees the units list, an exporter sees the reports.
 * Cost and margin stay behind CATALOGUE_PRICE_READ, which is checked separately when the response is built.
 * The sidebar in the web app (CATALOGUE_SECTIONS) must offer a section only to roles that this list lets in.
 */
final class CataloguePermissions {
    private CataloguePermissions() {}

    /** Quoted, comma-separated, for use inside hasAnyAuthority(...). */
    static final String ANY_CATALOGUE_ROLE =
            "'CATALOGUE_APPROVE','CATALOGUE_ADMIN','CATALOGUE_EXPORT','CATALOGUE_IMPORT','CATALOGUE_PUBLISH',"
            + "'CATALOGUE_PRICE_READ','CATALOGUE_PRICE_WRITE','CATALOGUE_PRICE_APPROVE'";
}

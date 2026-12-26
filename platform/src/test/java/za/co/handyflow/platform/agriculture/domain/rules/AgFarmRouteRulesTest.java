package za.co.handyflow.platform.agriculture.domain.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.Kind;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.RecordType;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmRouteRules.Target;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AgFarmRouteRulesTest {

    static final String B = "/api/v1/agriculture";
    static final UUID X = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID Y = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private static Target p(String path) { return AgFarmRouteRules.parse(B + path, null); }

    @Test
    @DisplayName("a path with a farm id names the farm, however deep")
    void farmRoutes() {
        for (String path : List.of("/farms/" + X, "/farms/" + X + "/animals", "/farms/" + X + "/cost-entries/totals", "/farms/" + X + "/registers/herd")) {
            Target t = p(path);
            assertThat(t.kind()).isEqualTo(Kind.FARM);
            assertThat(t.ids()).isEqualTo(List.of(X));
        }
    }

    @Test
    @DisplayName("/farms alone is the collection")
    void collection() {
        assertThat(p("/farms").kind()).isEqualTo(Kind.COLLECTION);
        assertThat(p("/farms/").kind()).isEqualTo(Kind.COLLECTION);
    }

    @Test
    @DisplayName("record routes name the kind of record and its id")
    void recordRoutes() {
        assertThat(p("/animals/" + X + "/weight-records").record()).isEqualTo(RecordType.ANIMAL);
        assertThat(p("/groups/" + X).record()).isEqualTo(RecordType.GROUP);
        assertThat(p("/crop-cycles/" + X + "/harvest-records").record()).isEqualTo(RecordType.CROP_CYCLE);
        assertThat(p("/health-events/" + X + "/complete").record()).isEqualTo(RecordType.HEALTH_EVENT);
        assertThat(p("/breeding-records/" + X + "/record-birth").record()).isEqualTo(RecordType.BREEDING_RECORD);
        assertThat(p("/scouting-records/" + X + "/resolve").record()).isEqualTo(RecordType.SCOUTING_RECORD);
        assertThat(p("/seasons/" + X + "/crop-cycles").record()).isEqualTo(RecordType.SEASON);
        assertThat(p("/inventory-items/" + X + "/receive").record()).isEqualTo(RecordType.INVENTORY_ITEM);
        assertThat(p("/movement-records/" + X + "/document").record()).isEqualTo(RecordType.MOVEMENT_RECORD);
        assertThat(p("/sales-allocations/" + X).record()).isEqualTo(RecordType.SALES_ALLOCATION);
        assertThat(p("/enterprises/" + X).record()).isEqualTo(RecordType.ENTERPRISE);
        assertThat(p("/production-areas/" + X + "/status").record()).isEqualTo(RecordType.PRODUCTION_AREA);
        assertThat(p("/cost-entries/groups/" + X + "/reverse").record()).isEqualTo(RecordType.COST_ALLOCATION_GROUP);
        assertThat(p("/animals/" + X).kind()).isEqualTo(Kind.RECORD);
        assertThat(p("/animals/" + X).ids()).isEqualTo(List.of(X));
    }

    @Test
    @DisplayName("evidence routes are evidence, not the animal, group or crop cycle")
    void evidence() {
        for (String owner : List.of("animals", "groups", "crop-cycles")) {
            assertThat(p("/" + owner + "/evidence/" + X + "/detach").record()).isEqualTo(RecordType.EVIDENCE);
            assertThat(p("/" + owner + "/evidence/" + X + "/download").record()).isEqualTo(RecordType.EVIDENCE);
            assertThat(p("/" + owner + "/" + X + "/evidence").record()).isNotNull();
        }
        assertThat(p("/animals/" + X + "/evidence").record()).isEqualTo(RecordType.ANIMAL);
    }

    @Test
    @DisplayName("shared catalogues and tenant-wide settings belong to no farm")
    void exempt() {
        for (String path : List.of("/species", "/species/" + X, "/species/defaults", "/crop-types", "/crop-types/" + X + "/deactivate",
                "/finance/settings", "/finance/equipment", "/suppliers")) {
            assertThat(p(path).kind()).isEqualTo(Kind.EXEMPT);
        }
    }

    @Test
    @DisplayName("the figures that add up several farms are summaries")
    void summaries() {
        for (String path : List.of("/dashboard", "/trends", "/profitability/overview")) assertThat(p(path).kind()).isEqualTo(Kind.SUMMARY);
    }

    @Test
    @DisplayName("audit by one id names the record; audit by several reads the ids parameter")
    void audit() {
        Target one = p("/audit/weights/" + X);
        assertThat(one.kind()).isEqualTo(Kind.RECORD);
        assertThat(one.record()).isEqualTo(RecordType.WEIGHT_RECORD);
        Target many = AgFarmRouteRules.parse(B + "/audit/animals", X + "," + Y);
        assertThat(many.record()).isEqualTo(RecordType.ANIMAL);
        assertThat(many.ids()).isEqualTo(List.of(X, Y));
        assertThat(AgFarmRouteRules.parse(B + "/audit/animals", null).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(AgFarmRouteRules.parse(B + "/audit/animals", X + ",not-an-id").kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(p("/audit/farms/" + X).kind()).isEqualTo(Kind.UNKNOWN);
    }

    @Test
    @DisplayName("a context path and a query string do not matter")
    void tolerant() {
        assertThat(AgFarmRouteRules.parse("/app" + B + "/animals/" + X + "?x=1", null).record()).isEqualTo(RecordType.ANIMAL);
    }

    @Test
    @DisplayName("anything else is unknown, so a restricted user is refused")
    void unknown() {
        for (String path : List.of("", "/", "/animals", "/animals/not-a-uuid", "/new-thing/" + X, "/farms/not-a-uuid", "/finance", "/profitability", "/cost-entries/" + X)) {
            assertThat(p(path).kind()).isEqualTo(Kind.UNKNOWN);
        }
        assertThat(AgFarmRouteRules.parse(null, null).kind()).isEqualTo(Kind.UNKNOWN);
        assertThat(AgFarmRouteRules.parse("/somewhere/else", null).kind()).isEqualTo(Kind.UNKNOWN);
    }

    @Test
    @DisplayName("the role template list belongs to no farm")
    void roleTemplates() {
        assertThat(p("/role-templates").kind()).isEqualTo(Kind.EXEMPT);
    }

    @Test
    @DisplayName("the farm access screen is its own kind, and nothing under it is guessed")
    void farmAccess() {
        assertThat(p("/farm-access").kind()).isEqualTo(Kind.ACCESS);
        assertThat(p("/farm-access/" + X).kind()).isEqualTo(Kind.UNKNOWN);
    }

    @Test
    @DisplayName("job cards: the list is a summary the service filters, a card is a record of its farm, a card's photo is evidence")
    void jobCards() {
        assertThat(p("/job-cards").kind()).isEqualTo(Kind.SUMMARY);
        assertThat(p("/farms/" + X + "/job-cards").kind()).isEqualTo(Kind.FARM);
        assertThat(p("/farms/" + X + "/job-cards").ids()).isEqualTo(List.of(X));
        for (String path : List.of("/job-cards/" + X, "/job-cards/" + X + "/approve", "/job-cards/" + X + "/checklist/" + Y,
                "/job-cards/" + X + "/time/" + Y, "/job-cards/" + X + "/evidence")) {
            assertThat(p(path).kind()).as(path).isEqualTo(Kind.RECORD);
            assertThat(p(path).record()).as(path).isEqualTo(RecordType.JOB_CARD);
            assertThat(p(path).ids()).as(path).isEqualTo(List.of(X));
        }
        assertThat(p("/job-cards/evidence/" + X + "/download").record()).isEqualTo(RecordType.EVIDENCE);
        assertThat(p("/job-cards/not-a-uuid").kind()).isEqualTo(Kind.UNKNOWN);
    }
}

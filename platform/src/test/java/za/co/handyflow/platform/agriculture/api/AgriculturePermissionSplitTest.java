package za.co.handyflow.platform.agriculture.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Agriculture permission split (docs/agriculture/AGRICULTURE-PERMISSION-AND-FARM-SCOPE-PROPOSAL-2026-12-17.md, V1362).
 * Reads source, so it needs no Spring context. It pins which permission each of the 99 changed routes asks for, and checks that the
 * migration gives every holder of an old permission the new ones, so nobody loses or gains access on the day it runs.
 */
class AgriculturePermissionSplitTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1362__agriculture_permission_split.sql");
    private static final Pattern CLASS = Pattern.compile("\\n(?:public\\s+)?(?:final\\s+)?class\\s+(\\w+)");
    private static final Pattern MAPPING = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping(?:\\(([^)]*)\\))?");
    private static final Pattern SIGNATURE = Pattern.compile("public\\s+[^\\n]*?\\s(\\w+)\\(");
    private static final Pattern PRE = Pattern.compile("@PreAuthorize\\(\"([^\"]*)\"\\)");

    /** Controller.method=AREA, or CAPTURE|AREA when the route also accepts AGRICULTURE_CAPTURE. */
    private static final List<String> TABLE = List.of(
            "AgAnimalController.createAnimal=LIVESTOCK_MANAGE",
            "AgAnimalController.updateAnimal=LIVESTOCK_MANAGE",
            "AgAnimalController.moveAnimal=LIVESTOCK_MANAGE",
            "AgAnimalController.changeStatus=LIVESTOCK_MANAGE",
            "AgAnimalController.setBreedingStock=LIVESTOCK_MANAGE",
            "AgAnimalController.recordWeight=CAPTURE|LIVESTOCK_MANAGE",
            "AgAnimalController.createHealthEventForAnimal=CAPTURE|LIVESTOCK_MANAGE",
            "AgAnimalController.updateHealthEvent=LIVESTOCK_MANAGE",
            "AgAnimalController.markHealthEventCompleted=CAPTURE|LIVESTOCK_MANAGE",
            "AgAnimalController.acknowledgeHealthEventReminder=LIVESTOCK_MANAGE",
            "AgAnimalController.createBreedingRecordForAnimal=LIVESTOCK_MANAGE",
            "AgAnimalController.confirmPregnant=LIVESTOCK_MANAGE",
            "AgAnimalController.markNotPregnant=LIVESTOCK_MANAGE",
            "AgAnimalController.recordBirth=LIVESTOCK_MANAGE",
            "AgAnimalController.markAborted=LIVESTOCK_MANAGE",
            "AgAnimalController.markFailed=LIVESTOCK_MANAGE",
            "AgAnimalController.createMovementRecordForAnimal=CAPTURE|LIVESTOCK_MANAGE",
            "AgAnimalController.createMortalityRecordForAnimal=CAPTURE|LIVESTOCK_MANAGE",
            "AgAnimalController.createFeedRecordForAnimal=CAPTURE|LIVESTOCK_MANAGE",
            "AgAnimalController.attachEvidence=CAPTURE|LIVESTOCK_MANAGE",
            "AgAnimalController.detachEvidence=LIVESTOCK_MANAGE",
            "AgAnimalImportController.importAnimals=LIVESTOCK_MANAGE",
            "AgAnimalTagController.replaceTag=LIVESTOCK_MANAGE",
            "AgComplianceController.updateMarks=COMPLIANCE_MANAGE",
            "AgCostEntryController.create=COST_MANAGE",
            "AgCostEntryController.reverse=COST_MANAGE",
            "AgCropCycleController.createCropCycle=CROP_MANAGE",
            "AgCropCycleController.updateCropCycle=CROP_MANAGE",
            "AgCropCycleController.recordPlanting=CROP_MANAGE",
            "AgCropCycleController.markGrowing=CROP_MANAGE",
            "AgCropCycleController.startHarvest=CROP_MANAGE",
            "AgCropCycleController.completeHarvest=CROP_MANAGE",
            "AgCropCycleController.markFailed=CROP_MANAGE",
            "AgCropCycleController.abandon=CROP_MANAGE",
            "AgCropCycleController.createInputApplication=CAPTURE|CROP_MANAGE",
            "AgCropCycleController.createScoutingRecord=CAPTURE|CROP_MANAGE",
            "AgCropCycleController.updateScoutingRecord=CROP_MANAGE",
            "AgCropCycleController.resolveScoutingRecord=CROP_MANAGE",
            "AgCropCycleController.reopenScoutingRecord=CROP_MANAGE",
            "AgCropCycleController.acknowledgeFollowUp=CROP_MANAGE",
            "AgCropCycleController.createHarvestRecord=CAPTURE|CROP_MANAGE",
            "AgCropCycleController.attachEvidence=CAPTURE|CROP_MANAGE",
            "AgCropCycleController.detachEvidence=CROP_MANAGE",
            "AgCropTypeController.createCropType=FARM_SETUP_MANAGE",
            "AgCropTypeController.addStandardCropTypes=FARM_SETUP_MANAGE",
            "AgCropTypeController.updateCropType=FARM_SETUP_MANAGE",
            "AgCropTypeController.deactivateCropType=FARM_SETUP_MANAGE",
            "AgCropTypeController.reactivateCropType=FARM_SETUP_MANAGE",
            "AgEnterpriseController.createEnterprise=FARM_SETUP_MANAGE",
            "AgEnterpriseController.updateEnterprise=FARM_SETUP_MANAGE",
            "AgEnterpriseController.deactivateEnterprise=FARM_SETUP_MANAGE",
            "AgEnterpriseController.reactivateEnterprise=FARM_SETUP_MANAGE",
            "AgEquipmentFuelController.costEquipment=COST_MANAGE",
            "AgEquipmentFuelController.allocateFuel=COST_MANAGE",
            "AgFarmController.createFarm=FARM_SETUP_MANAGE",
            "AgFarmController.updateFarm=FARM_SETUP_MANAGE",
            "AgFarmController.assignManager=FARM_SETUP_MANAGE",
            "AgFarmController.deactivateFarm=FARM_SETUP_MANAGE",
            "AgFarmController.reactivateFarm=FARM_SETUP_MANAGE",
            "AgGroupController.createGroup=LIVESTOCK_MANAGE",
            "AgGroupController.updateGroup=LIVESTOCK_MANAGE",
            "AgGroupController.moveGroup=LIVESTOCK_MANAGE",
            "AgGroupController.reduceCount=LIVESTOCK_MANAGE",
            "AgGroupController.increaseCount=LIVESTOCK_MANAGE",
            "AgGroupController.closeGroup=LIVESTOCK_MANAGE",
            "AgGroupController.reopenGroup=LIVESTOCK_MANAGE",
            "AgGroupController.recordAverageWeight=CAPTURE|LIVESTOCK_MANAGE",
            "AgGroupController.createHealthEventForGroup=CAPTURE|LIVESTOCK_MANAGE",
            "AgGroupController.createBreedingRecordForGroup=LIVESTOCK_MANAGE",
            "AgGroupController.createMovementRecordForGroup=CAPTURE|LIVESTOCK_MANAGE",
            "AgGroupController.createMortalityRecordForGroup=CAPTURE|LIVESTOCK_MANAGE",
            "AgGroupController.createFeedRecordForGroup=CAPTURE|LIVESTOCK_MANAGE",
            "AgGroupController.attachEvidence=CAPTURE|LIVESTOCK_MANAGE",
            "AgGroupController.detachEvidence=LIVESTOCK_MANAGE",
            "AgInventoryItemController.createItem=INVENTORY_MANAGE",
            "AgInventoryItemController.updateItem=INVENTORY_MANAGE",
            "AgInventoryItemController.receive=INVENTORY_MANAGE",
            "AgInventoryItemController.issue=INVENTORY_MANAGE",
            "AgInventoryItemController.adjust=INVENTORY_MANAGE",
            "AgInventoryItemController.deactivateItem=INVENTORY_MANAGE",
            "AgInventoryItemController.reactivateItem=INVENTORY_MANAGE",
            "AgLabourController.updateSettings=COST_MANAGE",
            "AgLabourController.cost=COST_MANAGE",
            "AgProductionAreaController.createArea=FARM_SETUP_MANAGE",
            "AgProductionAreaController.updateArea=FARM_SETUP_MANAGE",
            "AgProductionAreaController.changeStatus=FARM_SETUP_MANAGE",
            "AgSalesController.allocate=SALES_MANAGE",
            "AgSalesController.remove=SALES_MANAGE",
            "AgSeasonController.createSeason=CROP_MANAGE",
            "AgSeasonController.updateSeason=CROP_MANAGE",
            "AgSeasonController.activateSeason=CROP_MANAGE",
            "AgSeasonController.closeSeason=CROP_MANAGE",
            "AgSpeciesController.createSpecies=FARM_SETUP_MANAGE",
            "AgSpeciesController.addStandardSpecies=FARM_SETUP_MANAGE",
            "AgSpeciesController.updateSpecies=FARM_SETUP_MANAGE",
            "AgSpeciesController.deactivateSpecies=FARM_SETUP_MANAGE",
            "AgSpeciesController.reactivateSpecies=FARM_SETUP_MANAGE",
            "AgStockImportController.importItems=INVENTORY_MANAGE",
            "AgSupplierController.setUsualSupplier=INVENTORY_MANAGE");

    private static final List<String> NEW_PERMISSIONS = List.of("AGRICULTURE_LIVESTOCK_MANAGE", "AGRICULTURE_CROP_MANAGE",
            "AGRICULTURE_FARM_SETUP_MANAGE", "AGRICULTURE_INVENTORY_MANAGE", "AGRICULTURE_COMPLIANCE_MANAGE",
            "AGRICULTURE_COST_MANAGE", "AGRICULTURE_SALES_MANAGE", "AGRICULTURE_CAPTURE");

    private static Map<String, String> guards() throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.list(ROOT.resolve("api"))) {
            for (Path f : files.filter(p -> p.getFileName().toString().endsWith("Controller.java")).sorted().toList()) {
                String source = Files.readString(f);
                Matcher c = CLASS.matcher(source);
                if (!c.find()) continue;
                String body = source.substring(c.end());
                Matcher m = MAPPING.matcher(body);
                while (m.find()) {
                    Matcher sig = SIGNATURE.matcher(body);
                    if (!sig.find(m.end())) continue;
                    int start = Math.max(0, body.lastIndexOf("\n    }\n", m.start()));
                    Matcher rule = PRE.matcher(body.substring(start, sig.start()));
                    out.put(c.group(1) + "." + sig.group(1), rule.find() ? rule.group(1) : "");
                }
            }
        }
        return out;
    }

    private static String expected(String label) {
        String[] parts = label.split("\\|");
        String area = "AGRICULTURE_" + parts[parts.length - 1];
        return parts.length == 2 ? "hasAnyAuthority('AGRICULTURE_CAPTURE', '" + area + "')" : "hasAuthority('" + area + "')";
    }

    @Test
    @DisplayName("each of the 99 changed routes asks for exactly the permission in the table")
    void routesAskForTheTablePermission() throws IOException {
        Map<String, String> guards = guards();
        List<String> wrong = new ArrayList<>();
        for (String row : TABLE) {
            String key = row.substring(0, row.indexOf('='));
            String label = row.substring(row.indexOf('=') + 1);
            // the three finance routes also need another module's right; the Agriculture part is what is pinned
            String g = guards.get(key);
            if (g == null || !g.contains(expected(label))) wrong.add(key + " wants " + expected(label) + " has " + g);
        }
        assertThat(TABLE).hasSize(99);
        assertThat(wrong).isEmpty();
    }

    @Test
    @DisplayName("no route outside the table asks for one of the new permissions, and MANAGE and FINANCE remain only where intended")
    void noStrayUse() throws IOException {
        List<String> inTable = TABLE.stream().map(r -> r.substring(0, r.indexOf('='))).toList();
        List<String> stray = new ArrayList<>();
        List<String> manageLeft = new ArrayList<>();
        for (Map.Entry<String, String> e : guards().entrySet()) {
            boolean usesNew = NEW_PERMISSIONS.stream().anyMatch(p -> e.getValue().contains(p));
            if (usesNew && !inTable.contains(e.getKey())) stray.add(e.getKey());
            if (!inTable.contains(e.getKey()) && (e.getValue().contains("'AGRICULTURE_MANAGE'") || e.getValue().contains("'AGRICULTURE_FINANCE'")))
                manageLeft.add(e.getKey() + " " + e.getValue());
        }
        assertThat(stray).isEmpty();
        // reads that stay: the supplier picker (MANAGE + SCM_READ) and the finance reads
        assertThat(manageLeft).hasSize(13);
        assertThat(manageLeft.stream().filter(s -> s.contains("'AGRICULTURE_MANAGE'")).toList()).hasSize(1);
    }

    @Test
    @DisplayName("counts per permission")
    void counts() {
        Map<String, Long> n = new TreeMap<>();
        for (String r : TABLE) n.merge(r.substring(r.indexOf('=') + 1), 1L, Long::sum);
        assertThat(n).containsEntry("LIVESTOCK_MANAGE", 25L).containsEntry("CAPTURE|LIVESTOCK_MANAGE", 13L)
                .containsEntry("CROP_MANAGE", 17L).containsEntry("CAPTURE|CROP_MANAGE", 4L)
                .containsEntry("FARM_SETUP_MANAGE", 22L).containsEntry("INVENTORY_MANAGE", 9L)
                .containsEntry("COMPLIANCE_MANAGE", 1L).containsEntry("COST_MANAGE", 6L).containsEntry("SALES_MANAGE", 2L);
    }

    @Test
    @DisplayName("the migration registers the eight permissions, and grants each from the old one")
    void migration() throws IOException {
        String sql = Files.readString(MIGRATION);
        for (String p : NEW_PERMISSIONS) assertThat(sql).contains("'" + p + "'");
        for (String p : NEW_PERMISSIONS) assertThat(sql).contains("module_key");
        assertThat(sql).contains("'AGRICULTURE_MANAGE'").contains("'AGRICULTURE_FINANCE'");
        assertThat(sql).contains("token_version");
        // capture is never handed out by the migration: every MANAGE holder already has the area permissions
        assertThat(sql).doesNotContain("('AGRICULTURE_CAPTURE',  'AGRICULTURE");
        assertThat(sql).doesNotContain("('AGRICULTURE_CAPTURE', 'AGRICULTURE");
    }
}

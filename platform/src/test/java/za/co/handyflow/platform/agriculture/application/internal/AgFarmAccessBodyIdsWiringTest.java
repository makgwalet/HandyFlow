package za.co.handyflow.platform.agriculture.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The farm-access guard reads the URL. A farm named only in a request body slips past it, so the service must check it. This pins the
 * one body id that points at a different farm on purpose (a farm transfer); the others are pinned to the farm in the URL elsewhere.
 */
class AgFarmAccessBodyIdsWiringTest {

    private static String src(String name) throws IOException {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/agriculture/application/internal/" + name));
    }

    @Test void aFarmTransferChecksTheDestinationFarmAgainstTheUsersAccess() throws IOException {
        String s = src("AgMovementRecordService.java");
        int transfer = s.indexOf("case \"FARM_TRANSFER\"");
        int check = s.indexOf("AgFarmAccessRules.canUse(farmAccess.currentScope(), toFarm)");
        int move = s.indexOf("moveToFarm(toFarm", transfer);
        assertTrue(transfer > 0 && check > transfer, "the check is inside the farm transfer");
        assertTrue(check < move, "and happens before anything is moved");
    }

    @Test void theDestinationIsAnsweredAsAMissingFarm() throws IOException {
        String s = src("AgMovementRecordService.java");
        int check = s.indexOf("AgFarmAccessRules.canUse(farmAccess.currentScope(), toFarm)");
        assertTrue(s.substring(check, check + 200).contains("ResourceNotFoundException(\"Farm\""));
    }
}

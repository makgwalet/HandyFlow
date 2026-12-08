package za.co.handyflow.platform.fleet.domain.model;

/** Where an AARTO notice has got to. A fine that is not under AARTO stays at INFRINGEMENT_NOTICE. Only moves forward. */
public enum FineStage {
    INFRINGEMENT_NOTICE, COURTESY_LETTER, ENFORCEMENT_ORDER;

    public boolean canMoveTo(FineStage target) {
        return target.ordinal() > this.ordinal();
    }
}

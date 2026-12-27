package za.co.handyflow.platform.shared;

/** Asked at every request of an app: was the phone blocked or the session ended after the token was made? */
public interface WorkerGate {
    boolean open(WorkerToken token);
}

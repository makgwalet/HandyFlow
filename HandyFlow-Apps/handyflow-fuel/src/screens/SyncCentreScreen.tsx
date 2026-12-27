import React from "react";
import { Text } from "react-native";
import { useOutbox } from "@/offline/OutboxProvider";
import type { OutboxItem } from "@/offline/outbox";
import { Button } from "@/ui/Button";
import { Card, Screen } from "@/ui/Screen";
import { colors } from "@/ui/theme";

export const KIND_LABEL: Record<OutboxItem["kind"], string> = {
  DISPATCH: "Start trip",
  COMPLETE: "Delivery",
  FAILED_ATTEMPT: "Failed delivery",
  EVIDENCE: "Photo",
  DIP_READING: "Dip reading",
  RECEIVE_FUEL: "Fuel received",
  SHIFT_OPEN: "Open shift",
  SHIFT_CLOSE: "Close shift and cash-up",
  STAY_BOOK: "Book stay",
  STAY_CHECK_IN: "Check truck in",
  STAY_CHECK_OUT: "Check truck out",
};

export function SyncCentreScreen() {
  const { pending, failed, waiting, syncNow, retry, discard } = useOutbox();
  return (
    <Screen title="Sync centre">
      <Button label={pending.length ? `Send ${pending.length} now` : "Check for waiting items"} onPress={() => void syncNow()} />
      {pending.length === 0 && failed.length === 0 && waiting.length === 0 ? (
        <Card><Text style={{ color: colors.text, fontSize: 17 }}>Everything on this phone has been sent.</Text></Card>
      ) : null}
      {pending.map((i) => (
        <Card key={i.id}>
          <Text style={{ color: colors.text, fontSize: 17, fontWeight: "600" }}>{KIND_LABEL[i.kind]}</Text>
          <Text style={{ color: colors.muted }}>Saved {new Date(i.recordedAt).toLocaleString()}. Waiting to send{i.attempts ? `, tried ${i.attempts} time${i.attempts === 1 ? "" : "s"}` : ""}.</Text>
          {i.lastError ? <Text style={{ color: "#FCD34D" }}>{i.lastError}</Text> : null}
        </Card>
      ))}
      {waiting.map((i) => (
        <Card key={i.id}>
          <Text style={{ color: colors.text, fontSize: 17, fontWeight: "600" }}>{KIND_LABEL[i.kind]}: with your supervisor</Text>
          <Text style={{ color: "#FCD34D" }}>{i.lastError ?? "A supervisor has to decide about this."}</Text>
          <Text style={{ color: colors.muted }}>Nothing for you to do. It disappears here when it is settled.</Text>
        </Card>
      ))}
      {failed.map((i) => (
        <Card key={i.id}>
          <Text style={{ color: colors.text, fontSize: 17, fontWeight: "600" }}>{KIND_LABEL[i.kind]}: refused</Text>
          <Text style={{ color: "#FCA5A5" }}>{i.lastError ?? "The server refused this."}</Text>
          <Button label="Try again" tone="plain" onPress={() => void retry(i.id)} />
          <Button label="Discard" tone="danger" onPress={() => void discard(i.id)} />
        </Card>
      ))}
    </Screen>
  );
}

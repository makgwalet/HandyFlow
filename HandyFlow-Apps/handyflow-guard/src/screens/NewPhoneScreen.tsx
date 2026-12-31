import React, { useState } from "react";
import { KeyboardAvoidingView, Platform, StyleSheet, Text, TextInput, View } from "react-native";
import { activateReplacementDevice, PIN_PATTERN } from "@/api/guardAuth";
import { getDeviceId } from "@/auth/deviceStore";
import { Button } from "@/ui/Button";
import { colors, spacing } from "@/ui/theme";

/** For a guard whose phone was lost or broken: the supervisor gives a code, and this phone takes the place of the old one. Signing in follows after it. */
export function NewPhoneScreen({ onDone, onBack }: { onDone: (identifier: string) => void; onBack: () => void }) {
  const [identifier, setIdentifier] = useState("");
  const [code, setCode] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const ready = identifier.trim().length >= 3 && PIN_PATTERN.test(code);

  async function submit() {
    setBusy(true);
    setError(null);
    try {
      await activateReplacementDevice({ code, phoneOrEmployeeCode: identifier.trim(), newDeviceHardwareId: await getDeviceId(), newDeviceName: `${Platform.OS} ${Platform.Version}` });
      onDone(identifier.trim());
    } catch (e) {
      setError(e instanceof Error ? e.message : "That did not work");
      setBusy(false);
    }
  }

  return (
    <KeyboardAvoidingView style={styles.root} behavior={Platform.OS === "ios" ? "padding" : undefined}>
      <Text style={styles.title}>New phone</Text>
      <View style={styles.form}>
        <Text style={styles.label}>Ask your supervisor for a code. Your old phone stops working when you use it.</Text>
        <Text style={styles.label}>Your phone number or employee code</Text>
        <TextInput style={styles.input} value={identifier} onChangeText={setIdentifier} autoCapitalize="characters" autoCorrect={false} accessibilityLabel="Your phone number or employee code" />
        <Text style={styles.label}>6-digit code from your supervisor</Text>
        <TextInput style={styles.input} value={code} onChangeText={(t) => setCode(t.replace(/\D/g, "").slice(0, 6))} keyboardType="number-pad" maxLength={6} accessibilityLabel="6-digit code from your supervisor" />
        {error ? <Text accessibilityRole="alert" style={styles.error}>{error}</Text> : null}
        <Button label="Use this phone" onPress={submit} loading={busy} disabled={!ready} />
        <Button label="Back" onPress={onBack} disabled={busy} tone="plain" />
      </View>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg, justifyContent: "center", padding: spacing.lg },
  title: { color: colors.text, fontSize: 28, fontWeight: "700", marginBottom: spacing.lg, textAlign: "center" },
  form: { gap: spacing.sm },
  label: { color: colors.muted, fontSize: 14 },
  input: { backgroundColor: colors.surface, color: colors.text, borderColor: colors.border, borderWidth: 1, borderRadius: 12, minHeight: 52, paddingHorizontal: 14, fontSize: 18, marginBottom: spacing.sm },
  error: { color: colors.danger, marginBottom: spacing.sm },
});

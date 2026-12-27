import React, { useState } from "react";
import { KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text, View } from "react-native";
import { useAuth } from "@/auth/AuthContext";
import { Button } from "@/ui/Button";
import { Field } from "@/ui/Field";
import { colors, spacing } from "@/ui/theme";

const pinInput = { secureTextEntry: true, keyboardType: "number-pad" as const, maxLength: 6, autoComplete: "off" as const };

function Page({ title, intro, notice, children }: { title: string; intro?: string; notice?: string | null; children: React.ReactNode }) {
  return (
    <KeyboardAvoidingView style={styles.root} behavior={Platform.OS === "ios" ? "padding" : undefined}>
      <ScrollView contentContainerStyle={styles.body} keyboardShouldPersistTaps="handled">
        <Text accessibilityRole="header" style={styles.title}>{title}</Text>
        {intro ? <Text style={styles.intro}>{intro}</Text> : null}
        {notice ? <Text accessibilityRole="alert" style={styles.notice}>{notice}</Text> : null}
        <View style={styles.form}>{children}</View>
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

function useSend() {
  const [busy, setBusy] = useState(false), [error, setError] = useState<string | null>(null);
  const send = async (what: () => Promise<void>) => {
    setBusy(true);
    setError(null);
    try { await what(); } catch (e) { setError(e instanceof Error ? e.message : "That did not work. Try again."); } finally { setBusy(false); }
  };
  return { busy, error, setError, send };
}

/** The first screen on a new phone. */
export function RegisterScreen({ onEmail }: { onEmail: () => void }) {
  const { registerPhone, notice } = useAuth();
  const [code, setCode] = useState("");
  const { busy, error, send } = useSend();
  return (
    <Page title="HandyFlow Fuel" intro="Ask your supervisor for a code for this phone. It works for 15 minutes." notice={notice}>
      <Field label="Code" value={code} onChangeText={setCode} autoCapitalize="characters" autoCorrect={false} maxLength={12} />
      {error ? <Text accessibilityRole="alert" style={styles.error}>{error}</Text> : null}
      <Button label="Register this phone" loading={busy} disabled={code.replace(/[^A-Za-z0-9]/g, "").length < 8} onPress={() => void send(() => registerPhone(code))} />
      <Button label="Sign in with email" tone="plain" onPress={onEmail} />
    </Page>
  );
}

export function PinSignInScreen({ onEmail }: { onEmail: () => void }) {
  const { phone, people, signInWithPin, notice, expired } = useAuth();
  const [staffNo, setStaffNo] = useState(phone?.staffNo ?? (phone?.shared ? "" : people[0]?.staffNo ?? "")), [pin, setPin] = useState("");
  const { busy, error, send } = useSend();
  const submit = () => send(async () => { try { await signInWithPin(staffNo, pin); } finally { setPin(""); } });
  return (
    <Page title={phone?.company ?? "HandyFlow Fuel"} intro="Sign in with your staff number and PIN." notice={notice ?? (expired ? "Sign in again. What you saved on this phone is kept." : null)}>
      {phone?.shared ? people.map((p) => <Button key={p.userId} label={p.name} tone={p.staffNo === staffNo ? "primary" : "plain"} onPress={() => setStaffNo(p.staffNo)} />) : null}
      <Field label="Staff number or phone number" value={staffNo} onChangeText={setStaffNo} autoCapitalize="characters" autoCorrect={false} maxLength={40} />
      <Field label="PIN" value={pin} onChangeText={setPin} {...pinInput} onSubmitEditing={() => void submit()} />
      {error ? <Text accessibilityRole="alert" style={styles.error}>{error}</Text> : null}
      <Button label="Sign in" loading={busy} disabled={!staffNo.trim() || pin.length !== 6} onPress={() => void submit()} />
      <Text style={styles.intro}>Forgot your PIN? Your supervisor can give you a new one.</Text>
      <Button label="Sign in with email" tone="plain" onPress={onEmail} />
    </Page>
  );
}

/** After the first PIN, which the supervisor knows. */
export function ChoosePinScreen() {
  const { changePin, signOut } = useAuth();
  const [old, setOld] = useState(""), [pin, setPin] = useState(""), [again, setAgain] = useState("");
  const { busy, error, setError, send } = useSend();
  const submit = () => { if (pin !== again) { setError("The two new PINs are not the same."); return; } void send(() => changePin(old, pin)); };
  return (
    <Page title="Choose your own PIN" intro="Six digits that nobody else knows. Not a run such as 123456, and no repeats.">
      <Field label="The PIN you got" value={old} onChangeText={setOld} {...pinInput} />
      <Field label="New PIN" value={pin} onChangeText={setPin} {...pinInput} />
      <Field label="New PIN again" value={again} onChangeText={setAgain} {...pinInput} />
      {error ? <Text accessibilityRole="alert" style={styles.error}>{error}</Text> : null}
      <Button label="Save my PIN" loading={busy} disabled={old.length !== 6 || pin.length !== 6 || again.length !== 6} onPress={submit} />
      <Button label="Not now" tone="plain" onPress={() => void signOut()} />
    </Page>
  );
}

const styles = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  body: { flexGrow: 1, justifyContent: "center", padding: spacing.lg, gap: spacing.md },
  title: { color: colors.text, fontSize: 28, fontWeight: "800" },
  intro: { color: colors.muted, fontSize: 16 },
  form: { gap: spacing.md },
  error: { color: "#FCA5A5", fontSize: 15 },
  notice: { color: "#FCD34D", fontSize: 15 },
});

import React, { useCallback, useState } from 'react';
import { Alert, FlatList, Text, View, Pressable } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { useFocusEffect } from '@react-navigation/native';
import { useTheme } from '../design-system/ThemeProvider';
import { discardRefused, listRefusedMutations, PendingMutationRow, retryRefused, syncPendingMutations } from '../offline/queue';

/**
 * Writes the server refused for good. Each one says what it was and why, and can be dropped or sent again. Nothing here is sent or
 * dropped without the person pressing a button. A refused write stays until they deal with it.
 */
export function NotSentScreen() {
  const { colors, spacing, radius, typography } = useTheme();
  const [rows, setRows] = useState<PendingMutationRow[] | null>(null);

  const load = useCallback(async () => setRows(await listRefusedMutations()), []);
  useFocusEffect(useCallback(() => { void load(); }, [load]));

  const discard = (row: PendingMutationRow) =>
    Alert.alert(
      'Discard this record?',
      `"${row.entity_label}" was refused and has not been saved. If you discard it, it is gone from this phone and the farm will not have it.`,
      [
        { text: 'Keep it', style: 'cancel' },
        { text: 'Discard', style: 'destructive', onPress: async () => { await discardRefused(row.id); await load(); } },
      ]
    );

  const retry = async (row: PendingMutationRow) => {
    await retryRefused(row.id);
    const result = await syncPendingMutations();
    await load();
    if (result.refused > 0) Alert.alert('Refused again', result.errors[0]?.error ?? 'The server refused it again.');
  };

  const button = (label: string, onPress: () => void, danger?: boolean) => (
    <Pressable
      onPress={onPress}
      accessibilityRole="button"
      style={{ paddingVertical: spacing.sm, paddingHorizontal: spacing.md, borderRadius: radius.md, borderWidth: 1, borderColor: danger ? colors.danger : colors.border, marginRight: spacing.sm }}
    >
      <Text style={[typography.bodyStrong, { color: danger ? colors.danger : colors.textPrimary }]}>{label}</Text>
    </Pressable>
  );

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: colors.background }} edges={['bottom']}>
      <FlatList
        data={rows ?? []}
        keyExtractor={(r) => r.id}
        contentContainerStyle={{ padding: spacing.lg }}
        ListHeaderComponent={
          <Text style={[typography.body, { color: colors.textSecondary, marginBottom: spacing.lg }]}>
            These records were refused by the server, so they are not saved on the farm. Check the reason. If the problem is fixed, send it again. If it is not wanted, discard it.
          </Text>
        }
        ListEmptyComponent={rows === null ? null : <Text style={[typography.body, { color: colors.textSecondary }]}>Nothing was refused.</Text>}
        renderItem={({ item }) => (
          <View style={{ backgroundColor: colors.surfaceElevated, borderColor: colors.border, borderWidth: 1, borderRadius: radius.md, padding: spacing.md, marginBottom: spacing.md }}>
            <Text style={[typography.bodyStrong, { color: colors.textPrimary }]}>{item.entity_label}</Text>
            <Text style={[typography.caption, { color: colors.textSecondary, marginTop: 2 }]}>Entered {new Date(item.created_at).toLocaleString()}</Text>
            <Text style={[typography.body, { color: colors.danger, marginTop: spacing.sm }]}>{item.last_error || 'The server gave no reason.'}</Text>
            <View style={{ flexDirection: 'row', marginTop: spacing.md }}>
              {button('Send again', () => void retry(item))}
              {button('Discard', () => discard(item), true)}
            </View>
          </View>
        )}
      />
    </SafeAreaView>
  );
}

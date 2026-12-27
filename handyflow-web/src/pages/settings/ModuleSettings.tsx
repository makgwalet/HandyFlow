// src/pages/settings/ModuleSettings.tsx — the settings of one application inside its own pages. The same cards, bar and history as in Settings.
import { useMemo } from 'react'
import { Link } from 'react-router-dom'
import { EmptyState } from '../../components/ui/EmptyState'
import { ErrorState } from '../../components/ui/ErrorState'
import { Skeleton } from '../../components/ui/Skeleton'
import { COMPANY, useDefinitions } from './registry.api'
import { fieldId } from './registry.logic'
import { ReviewBar } from './ReviewBar'
import { SettingCard } from './SettingCard'
import { useSettingChanges } from './useSettingChanges'
import './settings.css'

export function ModuleSettings({ module }: { module: string }) {
  const q = useDefinitions(), section = q.data?.sections.find(s => s.module === module)
  const settings = useMemo(() => section?.cards.flatMap(c => c.settings) ?? [], [section])
  const changes = useSettingChanges(COMPANY, settings)
  const failed = q.isError ? q : changes.values.isError ? changes.values : null
  if (failed) return <ErrorState title="The settings could not be loaded" error={failed.error} retrying={failed.isFetching} onRetry={() => void failed.refetch()} />
  if (!q.data || !changes.values.data) return <Skeleton shape="form" count={6} label="Loading settings" />
  if (!section) return <EmptyState title="No settings for you here" text="Your role does not cover the settings of this application. Ask an administrator." />
  return (
    <div className="hf-settings inside">
      <p className="help">These are also in <Link to={`/settings?tab=${module}`}>Settings</Link>, where a branch or depot can have its own.</p>
      <div className="cards">{section.cards.filter(c => !c.screen).map(c => <SettingCard key={c.key} card={c} scope={COMPANY} changes={changes} />)}</div>
      <ReviewBar changes={changes} where="" onWrong={key => document.getElementById(fieldId(key))?.focus()} />
    </div>
  )
}

/** For a page that has its own form for the same values. Nothing when the company or the person does not have them in Settings. */
export function AlsoInSettings({ module }: { module: string }) {
  const listed = useDefinitions().data?.sections.some(s => s.module === module)
  return listed ? <p style={{ margin: '0 0 14px', fontSize: 13, color: 'var(--hf-text-muted)' }}>These choices are also in <Link to={`/settings?tab=${module}`}>Settings</Link>, with who changed them and when.</p> : null
}

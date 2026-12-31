// src/navigation/moduleCatalogue.ts
//
// A module's name, icon, colour, category and description come from the server (table module_catalogue, GET /api/v1/billing/modules), and from
// nowhere else in the web. Only what the web itself decides is here: which picture belongs to an icon name, and which theme colours to a family.
// Routes are in modules.ts.
import {
  Banknote, BookOpen, Box, Briefcase, Building2, Calculator, Calendar, CalendarCheck, CalendarClock, Car, CheckSquare, ClipboardCheck, FilePen, FileSearch, FileText, Fuel,
  Globe, GraduationCap, Handshake, HardHat, Headphones, HeartPulse, Landmark, Layers, Map as MapIcon, Megaphone, Package, Palette, PartyPopper, Receipt, Scale, Settings, Shield, ShieldCheck,
  ShoppingCart, Truck, UserCheck, UserCog, Users, UserSearch, Wallet, Warehouse, Wheat, Wrench, Zap,
} from 'lucide-react'
import type { ElementType } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiClient } from '../api/client'
import { moduleKeys } from '../api/queryKeys'

/** One row of GET /api/v1/billing/modules. monthlyPrice is before VAT; 0 means that no price was decided yet, unless free is true. */
export interface CatalogueModule {
  key: string; name: string; shortName: string; summary: string | null; description: string | null
  icon: string | null; colour: string | null; category: string | null
  kind: 'SOLD' | 'CORE' | 'SERVICE'; audience?: 'BUSINESS' | 'CLIENTS'; atSignup?: boolean; free?: boolean
  monthlyPrice: number | string; sortOrder: number; trialDays?: number
}

/** Add a picture here when a module gets an icon that is not in the list; until then it shows the box. scripts/check-navigation.mjs checks the ones in the migration. */
export const MODULE_ICONS: Record<string, ElementType> = {
  Banknote, BookOpen, Box, Briefcase, Building2, Calculator, Calendar, CalendarCheck, CalendarClock, Car, CheckSquare, ClipboardCheck, FilePen, FileSearch, FileText, Fuel,
  Globe, GraduationCap, Handshake, HardHat, Headphones, HeartPulse, Landmark, Layers, Map: MapIcon, Megaphone, Package, Palette, PartyPopper, Receipt, Scale, Settings, Shield, ShieldCheck,
  ShoppingCart, Truck, UserCheck, UserCog, Users, UserSearch, Wallet, Warehouse, Wheat, Wrench, Zap,
}

export const moduleIcon = (name: string | null | undefined): ElementType => (name && MODULE_ICONS[name]) || Package

export interface Tone { bg: string; color: string }

const FAMILIES = ['info', 'violet', 'success', 'accent', 'warning', 'danger', 'sky', 'orange']

export function moduleTone(colour: string | null | undefined): Tone {
  const f = (colour ?? '').toLowerCase()
  if (FAMILIES.includes(f)) return { bg: `var(--hf-${f}-soft)`, color: `var(--hf-${f}-text-strong)` }
  if (f === 'indigo') return { bg: 'var(--hf-indigo-soft)', color: 'var(--hf-indigo-text)' }
  return { bg: 'var(--hf-surface-sunken)', color: 'var(--hf-text-tertiary)' }
}

const CATEGORY_LABELS: Record<string, string> = {
  INDUSTRY: 'Industry', FINANCE: 'Finance', PEOPLE: 'People', OPERATIONS: 'Operations', COMPLIANCE: 'Compliance', PROFESSIONAL: 'Professional services',
}
export const categoryLabel = (code: string | null | undefined) => CATEGORY_LABELS[code ?? ''] ?? readable(code ?? 'OTHER')

/** "supply_chain" as "Supply chain": only for a key the server said nothing about, for example when the catalogue could not be loaded. */
export function readable(key: string): string {
  const words = key.replace(/[_-]+/g, ' ').trim().toLowerCase()
  return words.charAt(0).toUpperCase() + words.slice(1)
}

export async function fetchModuleCatalogue(): Promise<CatalogueModule[]> {
  // The real client unwraps ApiResponse; mocked clients in tests may not.
  const d = (await apiClient.get('/api/v1/billing/modules')).data
  return Array.isArray(d) ? d : Array.isArray(d?.data) ? d.data : []
}

/** The same for every company. Kept for five minutes and read again after that; HandyFlow changes it rarely and nothing depends on it at once. */
export function useModuleCatalogue() {
  return useQuery<CatalogueModule[]>({ queryKey: moduleKeys.catalogue, queryFn: fetchModuleCatalogue, staleTime: 5 * 60 * 1000 })
}

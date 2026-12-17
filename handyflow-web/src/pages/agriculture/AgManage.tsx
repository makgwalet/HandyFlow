// src/pages/agriculture/AgManage.tsx
// Shows its children only to a person who can change that area of Agriculture (see agAccess.ts). Wrap create, edit, delete and
// status buttons so a person is not offered actions the server will refuse. `area` is required so every use says what it changes.
import type { ReactNode } from "react"
import type { AgArea } from "./agAccess"
import { useAgAccess } from "./useAgAccess"

export default function AgManage({ area, children }: { area: AgArea; children: ReactNode }) {
  return useAgAccess(area) ? <>{children}</> : null
}

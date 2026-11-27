export type PaperSize = "A4" | "A5"
export type PrintSize = "NORMAL" | "LARGE"

export interface DesignSettings {
  accent: string; paper: PaperSize; fontSize: PrintSize; footer: string | null
  employerContributions: boolean; leaveBalances: boolean; taxReferences: boolean; bankDetails: boolean
}

export interface DesignResponse extends DesignSettings {
  clientId: string; saved: boolean; hasLogo: boolean; updatedByName?: string | null; updatedAt?: string | null
}

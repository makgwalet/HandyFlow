// src/pages/invoicing/CreateQuotePage.tsx
// The routes' entry points for writing a quote or an invoice; the work is done by DocumentEditor.
import { useParams } from 'react-router-dom'
import { DocumentEditor } from './DocumentEditor'

export function CreateQuotePage() { return <DocumentEditor kind="quote" /> }
export function EditQuotePage() { const { id } = useParams(); return <DocumentEditor kind="quote" editId={id} /> }
export function CreateInvoicePage() { return <DocumentEditor kind="invoice" /> }
export function EditInvoicePage() { const { id } = useParams(); return <DocumentEditor kind="invoice" editId={id} /> }

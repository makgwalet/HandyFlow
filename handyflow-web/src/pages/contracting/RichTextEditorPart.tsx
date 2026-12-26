// src/pages/contracting/RichTextEditorPart.tsx — the text editor is as large as the rest of the module, so it is fetched when somebody starts to write.
import type { ComponentProps } from 'react'
import { Part } from '../../components/ui/ErrorBoundary'
import { lazyPage } from '../../lib/lazyPage'

const Editor = lazyPage(() => import('./RichTextEditor'), 'RichTextEditor')

export const RichTextEditor = (p: ComponentProps<typeof Editor>) => <Part name="The text editor" shape="chart"><Editor {...p} /></Part>

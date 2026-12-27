// src/pages/measures/useDownload.ts — fetches a report with a link that works for five minutes; the browser saves it as any other file.
import { useMutation } from '@tanstack/react-query'
import { measuresApi } from './measures.api'

const BASE = import.meta.env.VITE_API_URL || 'http://localhost:8080'
export const useDownload = () => useMutation({ mutationFn: measuresApi.link, onSuccess: path => window.location.assign(BASE + path) })

// src/pages/security/BranchesTab.tsx
import { useState } from "react"
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query"
import { apiClient } from "../../api/client"
import { GitBranch, Plus, Pencil, Trash2, AlertTriangle, MapPin } from "lucide-react"
import RegionsPanel from "./RegionsPanel"
import type { RegionInfo } from "./regionAccessLogic"
import { moveWarning, regionOfBranch } from "./regionsLogic"
import { accessErrorText } from "./siteScopeLogic"
import SecOnly from "./SecOnly"
import { useSecurityAccess } from "./useSecurityAccess"

interface Branch {
  id: string; tenantId: string; name: string
  region: string | null; description: string | null
  active: boolean; createdAt: string; updatedAt: string
}

const inp = { width:"100%", padding:"8px 12px", borderRadius:8, border:"1px solid var(--hf-border)", fontSize:13, outline:"none", boxSizing:"border-box" as const }
const btn = (bg: string, color="var(--hf-text-on-solid)") => ({ padding:"8px 16px", borderRadius:8, border:"none", background:bg, color, fontSize:13, cursor:"pointer", fontWeight:600 as const })
const sbtn = { padding:"8px 16px", borderRadius:8, border:"1px solid var(--hf-border)", background:"var(--hf-surface)", fontSize:13, cursor:"pointer", color:"var(--hf-text-secondary)" as const }

export default function BranchesTab() {
  const access = useSecurityAccess()
  const qc = useQueryClient()
  const [view, setView] = useState<"list"|"create"|"edit">("list")
  const [editing, setEditing] = useState<Branch | null>(null)
  const [err, setErr] = useState("")
  const [form, setForm] = useState({ name:"", regionId:"", description:"" })

  const { data: branches = [], isLoading } = useQuery<Branch[]>({
    queryKey: ["branches"],
    queryFn: async () => {
      const r = await apiClient.get("/api/v1/security/branches")
      return (r.data?.data ?? r.data) as Branch[]
    },
  })

  const { data: regions = [] } = useQuery<RegionInfo[]>({
    queryKey: ["security-regions"],
    queryFn: async () => {
      const r = await apiClient.get("/api/v1/security/regions")
      const p = r.data?.data ?? r.data
      return Array.isArray(p) ? p as RegionInfo[] : []
    },
  })

  const refresh = () => { qc.invalidateQueries({queryKey:["branches"]}); qc.invalidateQueries({queryKey:["security-branches"]}); qc.invalidateQueries({queryKey:["security-regions"]}); qc.invalidateQueries({queryKey:["site-access-overview"]}); qc.invalidateQueries({queryKey:["my-site-scope"]}) }
  const regionName = (id: string) => regions.find(r => r.id === id)?.name ?? ""

  // The branch is saved first, then put in (or taken out of) its region. The branch's text label follows its region on the server.
  const createMut = useMutation({
    mutationFn: async (f: typeof form) => {
      const r = await apiClient.post("/api/v1/security/branches", { name: f.name, region: regionName(f.regionId), description: f.description })
      const id = (r.data?.data ?? r.data)?.id as string | undefined
      if (f.regionId && id) await apiClient.put(`/api/v1/security/branches/${id}/region`, { regionId: f.regionId })
      return r
    },
    onSuccess: () => { refresh(); setView("list"); setErr("") },
    onError: (e: unknown) => { refresh(); setErr(accessErrorText(e, "Failed to create branch")) },
  })
  const updateMut = useMutation({
    mutationFn: async (v: { id: string; form: typeof form; before: string }) => {
      await apiClient.put(`/api/v1/security/branches/${v.id}`, { name: v.form.name, region: regionName(v.form.regionId), description: v.form.description })
      if (v.form.regionId !== v.before) await apiClient.put(`/api/v1/security/branches/${v.id}/region`, { regionId: v.form.regionId || null })
    },
    onSuccess: () => { refresh(); setView("list"); setErr("") },
    onError: (e: unknown) => { refresh(); setErr(accessErrorText(e, "Failed to update branch")) },
  })
  const deleteMut = useMutation({
    mutationFn: (id: string) => apiClient.delete(`/api/v1/security/branches/${id}`),
    onSuccess: () => { refresh(); setErr("") },
    onError: (e: unknown) => setErr(accessErrorText(e, "Failed to deactivate branch")),
  })

  function openCreate() { setEditing(null); setForm({name:"",regionId:"",description:""}); setView("create"); setErr("") }
  function openEdit(b: Branch) { setEditing(b); setForm({name:b.name,regionId:regionOfBranch(regions,b.id),description:b.description??""}); setView("edit"); setErr("") }
  function submit() {
    if (view==="edit" && editing) updateMut.mutate({id:editing.id,form,before:regionOfBranch(regions,editing.id)})
    else createMut.mutate(form)
  }
  const moving = moveWarning(regions, editing?.id ?? "", form.regionId)

  const th = (l: string) => (
    <th key={l} style={{textAlign:"left",padding:"9px 14px",fontSize:11,fontWeight:700,color:"var(--hf-text-faint)",textTransform:"uppercase" as const,letterSpacing:"0.5px"}}>{l}</th>
  )

  return (
    <div style={{fontFamily:"'Inter',system-ui,sans-serif"}}>
      <div style={{display:"flex",justifyContent:"space-between",alignItems:"center",marginBottom:20}}>
        <div style={{display:"flex",alignItems:"center",gap:10}}>
          <div style={{background:"var(--hf-info)",borderRadius:10,padding:8}}><GitBranch size={18} style={{ color: 'var(--hf-text-on-solid)' }}/></div>
          <div>
            <h2 style={{margin:0,fontSize:18,fontWeight:700,color:"var(--hf-text)"}}>Branches</h2>
            <p style={{margin:0,fontSize:12,color:"var(--hf-text-faint)"}}>Regional / operational subdivisions — assign sites and guards per branch</p>
          </div>
        </div>
        <SecOnly when={access.siteManage}>
        <button style={{...btn("var(--hf-info)"),display:"flex",alignItems:"center",gap:6}} onClick={openCreate}>
          <Plus size={14}/> New Branch
        </button>
        </SecOnly>
      </div>

      {err && (
        <div style={{background:"var(--hf-danger-soft)",border:"1px solid var(--hf-danger-border)",borderRadius:8,padding:"10px 14px",marginBottom:16,fontSize:13,color:"var(--hf-danger-text-strong)",display:"flex",alignItems:"center",gap:8}}>
          <AlertTriangle size={14}/> {err}
        </div>
      )}

      <RegionsPanel />

      {/* FORM */}
      {(view==="create"||view==="edit") && (
        <div style={{background:"var(--hf-surface)",border:"1px solid var(--hf-border)",borderRadius:12,padding:24,marginBottom:20}}>
          <h3 style={{margin:"0 0 20px",fontSize:16,fontWeight:700,color:"var(--hf-text)"}}>{view==="edit"?"Edit Branch":"New Branch"}</h3>
          <div style={{display:"grid",gridTemplateColumns:"1fr 1fr",gap:16,marginBottom:16}}>
            <div>
              <label style={{display:"block",fontSize:12,fontWeight:600,color:"var(--hf-text-secondary)",marginBottom:5}}>Branch Name *</label>
              <input placeholder="e.g. Gauteng Region, VIP/CP Division" value={form.name} onChange={e=>setForm(p=>({...p,name:e.target.value}))} style={inp}/>
            </div>
            <div>
              <label style={{display:"block",fontSize:12,fontWeight:600,color:"var(--hf-text-secondary)",marginBottom:5}}>Region</label>
              <select aria-label="Region" value={form.regionId} onChange={e=>setForm(p=>({...p,regionId:e.target.value}))} style={{...inp,background:"var(--hf-surface)"}}>
                <option value="">— No region —</option>
                {regions.map(r=><option key={r.id} value={r.id}>{r.name}</option>)}
              </select>
              {regions.length===0 && <div style={{fontSize:11,color:"var(--hf-text-muted)",marginTop:4}}>No regions yet. Add one in the Regions box above.</div>}
              {moving && <div role="status" style={{fontSize:11,color:"var(--hf-warning-text)",marginTop:4}}>{moving}</div>}
            </div>
            <div style={{gridColumn:"1/-1"}}>
              <label style={{display:"block",fontSize:12,fontWeight:600,color:"var(--hf-text-secondary)",marginBottom:5}}>Description</label>
              <input placeholder="Optional — describe the branch scope" value={form.description} onChange={e=>setForm(p=>({...p,description:e.target.value}))} style={inp}/>
            </div>
          </div>
          <div style={{display:"flex",gap:8}}>
            <button style={sbtn} onClick={()=>setView("list")}>Cancel</button>
            <button style={{...btn("var(--hf-info)"),opacity:!form.name?0.5:1}} disabled={!form.name} onClick={submit}>
              {view==="edit"?"Save Changes":"Create Branch"}
            </button>
          </div>
        </div>
      )}

      {/* LIST */}
      {isLoading
        ? <div style={{textAlign:"center",padding:"40px 0",color:"var(--hf-text-faint)"}}>Loading…</div>
        : branches.length===0
          ? <div style={{textAlign:"center",padding:"60px 0",color:"var(--hf-text-faint)"}}>
              <GitBranch size={32} strokeWidth={1.5} style={{margin:"0 auto 12px",display:"block"}}/>
              <p style={{margin:"0 0 4px",fontWeight:600,color:"var(--hf-text-secondary)"}}>No branches yet</p>
              <p style={{margin:0,fontSize:13}}>Create branches to scope regional managers, payroll, and site assignments.</p>
            </div>
          : <div style={{background:"var(--hf-surface)",border:"1px solid var(--hf-border)",borderRadius:12,overflow:"hidden"}}>
              <table style={{width:"100%",borderCollapse:"collapse",fontSize:13}}>
                <thead><tr style={{borderBottom:"2px solid var(--hf-border)",background:"var(--hf-surface-muted)"}}>
                  {["Branch Name","Region","Description","Status","Actions"].map(th)}
                </tr></thead>
                <tbody>{branches.map(b=>(
                  <tr key={b.id} style={{borderBottom:"1px solid var(--hf-border-subtle)"}}>
                    <td style={{padding:"11px 14px"}}>
                      <div style={{display:"flex",alignItems:"center",gap:8}}>
                        <div style={{width:32,height:32,borderRadius:8,background:"var(--hf-info-soft)",display:"flex",alignItems:"center",justifyContent:"center"}}>
                          <GitBranch size={14} style={{ color: 'var(--hf-info-text)' }}/>
                        </div>
                        <span style={{fontWeight:600,color:"var(--hf-text)"}}>{b.name}</span>
                      </div>
                    </td>
                    <td style={{padding:"11px 14px"}}>
                      {b.region
                        ? <span style={{display:"flex",alignItems:"center",gap:4,fontSize:12,color:"var(--hf-text-secondary)",fontWeight:600}}>
                            <MapPin size={11}/> {b.region}
                          </span>
                        : <span style={{color:"var(--hf-text-disabled)",fontSize:12}}>—</span>
                      }
                    </td>
                    <td style={{padding:"11px 14px",color:"var(--hf-text-muted)",fontSize:12,maxWidth:260}}>
                      <span style={{display:"block",overflow:"hidden",textOverflow:"ellipsis",whiteSpace:"nowrap" as const}}>{b.description ?? "—"}</span>
                    </td>
                    <td style={{padding:"11px 14px"}}>
                      <span style={{background:b.active?"var(--hf-success-soft-strong)":"var(--hf-surface-sunken)",color:b.active?"var(--hf-success-text-strong)":"var(--hf-text-muted)",borderRadius:6,padding:"2px 8px",fontSize:11,fontWeight:700}}>
                        {b.active?"Active":"Inactive"}
                      </span>
                    </td>
                    <td style={{padding:"11px 14px"}}>
                      <div style={{display:"flex",gap:6}}>
                        <SecOnly when={access.siteManage}>
                        <button style={{display:"flex",alignItems:"center",gap:4,padding:"5px 10px",borderRadius:7,border:"1px solid var(--hf-border)",background:"var(--hf-surface-muted)",fontSize:12,cursor:"pointer",color:"var(--hf-text-secondary)"}}
                          onClick={()=>openEdit(b)}>
                          <Pencil size={11}/> Edit
                        </button>
                        </SecOnly>
                        {b.active && (
                          <SecOnly when={access.siteManage}>
                          <button style={{display:"flex",alignItems:"center",gap:4,padding:"5px 10px",borderRadius:7,border:"1px solid var(--hf-danger-border)",background:"var(--hf-danger-soft)",fontSize:12,cursor:"pointer",color:"var(--hf-danger-text-strong)"}}
                            onClick={()=>{ if(confirm(`Deactivate branch "${b.name}"?`)) deleteMut.mutate(b.id) }}>
                            <Trash2 size={11}/> Deactivate
                          </button>
                          </SecOnly>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}</tbody>
              </table>
            </div>
      }

      <div style={{marginTop:20,padding:"14px 16px",background:"var(--hf-surface-muted)",border:"1px solid var(--hf-border)",borderRadius:10,fontSize:12,color:"var(--hf-text-muted)"}}>
        <strong style={{color:"var(--hf-text-secondary)"}}>Note:</strong> Assigning sites and guards to branches is done via their respective edit forms (Sites tab → edit site → Branch, Guards tab → edit guard → Primary Branch).
        Who sees which branches and regions is set per user under Settings → Team → Site access.
      </div>
    </div>
  )
}

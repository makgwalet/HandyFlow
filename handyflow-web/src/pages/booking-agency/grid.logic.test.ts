import { describe, expect, it } from 'vitest'
import * as g from './grid.logic'

const eq = (actual: unknown, expected: unknown, _label?: string) => expect(actual).toEqual(expected)

describe('diary grid and booking flow rules', () => {
  it('works through the rules', () => {
    eq(g.isoWeekday('2026-12-13'),7,'sunday'); eq(g.isoWeekday('2026-12-14'),1,'monday')
    eq(g.weekOf('2026-12-13')[0],'2026-12-07','week start'); eq(g.weekOf('2026-12-13')[6],'2026-12-13','week end')
    eq(g.friendlyDate('2026-12-14','2026-12-13'),'Tomorrow','tomorrow')
    const w: any={resourceId:'a',custom:true,days:[{weekday:1,openTime:'08:00:00',closeTime:'17:00:00',breakStart:'12:00:00',breakEnd:'13:00:00'},{weekday:6,openTime:'08:00:00',closeTime:'13:00:00',breakStart:null,breakEnd:null}]}
    eq(g.windowFor(w,null,null,1),{open:480,close:1020,breakStart:720,breakEnd:780},'window mon'); eq(g.windowFor(w,null,null,2),null,'day off')
    eq(g.windowFor(undefined,'09:00:00','17:00:00',3),{open:540,close:1020,breakStart:null,breakEnd:null},'fallback')
    eq(g.gridRange([{open:480,close:1020,breakStart:null,breakEnd:null},null],[]),{startHour:8,endHour:17},'range')
    eq(g.gridRange([],[]),{startHour:7,endHour:19},'default range')
    eq(g.gridRange([{open:480,close:1020,breakStart:null,breakEnd:null}],[{startDatetime:'2026-12-14T06:30:00',endDatetime:'2026-12-14T07:00:00'}]),{startHour:6,endHour:17},'range grows')
    eq(g.blockPosition({startDatetime:'2026-12-14T09:30:00',endDatetime:'2026-12-14T10:15:00'},8),{top:90,height:45},'block')
    eq(g.slotFromOffset(97,8),'09:30','slot'); eq(g.slotFromOffset(-5,8),'08:00','slot neg')
    const bk=(id: number,r: string,s: string,e: string,st: any,n='A',p: string|null=null): any=>({id,resourceId:r,resourceName:r,startDatetime:s,endDatetime:e,status:st,customerName:n,customerPhone:p,customerEmail:null,bookingNumber:'B'+id,offeringName:'Cut'})
    const L=[bk(1,'a','2026-12-14T09:00:00','2026-12-14T09:30:00','CONFIRMED','Thandi','082 111'),bk(2,'a','2026-12-14T10:00:00','2026-12-14T10:30:00','COMPLETED','Thandi','082111'),bk(3,'b','2026-12-14T09:00:00','2026-12-14T09:30:00','CANCELLED','Sipho'),bk(4,'b','2026-12-15T09:00:00','2026-12-15T09:30:00','CONFIRMED','Sipho')]
    eq(g.countsByDate(L),{'2026-12-14':2,'2026-12-15':1},'counts')
    eq(g.bookingsOn(L,'2026-12-14',false).length,2,'on day'); eq(g.bookingsOn(L,'2026-12-14',true).length,3,'on day with cancelled')
    const s=g.daySummary(g.bookingsOn(L,'2026-12-14',false),true,'09:45'); eq([s.total,s.confirmed,s.completed,s.next],[2,1,1,null],'summary')
    eq(g.daySummary(g.bookingsOn(L,'2026-12-14',false),false,'23:00').next?.id,1,'next other day')
    const W=[bk(5,'a','2026-12-14T11:00:00','2026-12-14T11:30:00','PENDING','Zed')]; const sw=g.daySummary(W,false,'00:00'); eq([sw.total,sw.confirmed,sw.waiting,sw.next?.id],[1,0,1,5],'waiting booking')
    eq(g.filterBookings(W,'upcoming','','2026-12-14').length,1,'waiting is upcoming')
    eq(g.partOfDay('11:45'),'Morning','pod'); eq(g.partOfDay('12:00'),'Afternoon','pod2'); eq(g.partOfDay('17:00'),'Evening','pod3')
    const av: any={clientId:'c',offeringId:'o',date:'d',durationMinutes:30,bufferMinutes:0,resources:[{resourceId:'a',resourceName:'A',starts:['09:00:00','09:15:00']},{resourceId:'b',resourceName:'B',starts:['09:15:00','13:00:00']}]}
    eq(g.timeOptions(av,null).map(o=>o.time+':'+o.resourceIds.join('')),['09:00:a','09:15:ab','13:00:b'],'options anyone')
    eq(g.timeOptions(av,'b').map(o=>o.time),['09:15','13:00'],'options b'); eq(g.groupByPartOfDay(g.timeOptions(av,null)).map(x=>x.part),['Morning','Afternoon'],'groups')
    eq(g.pickLeastBusy(['a','b'],L),'b','least busy')
    eq(g.filterBookings(L,'upcoming','','2026-12-14').map(b=>b.id),[1,4],'upcoming'); eq(g.filterBookings(L,'today','','2026-12-14').map(b=>b.id),[1,2],'today')
    eq(g.filterBookings(L,'all','sipho','2026-12-14').map(b=>b.id),[4,3],'search'); eq(g.filterBookings(L,'done','','x').map(b=>b.id),[2],'done')
    eq(g.filterCounts(L,'2026-12-14'),{upcoming:2,today:2,done:1,cancelled:1,all:4},'filter counts')
    eq(g.pastCustomers(L,'tha'),[{name:'Thandi',phone:'082 111',email:'',visits:2}],'past customers'); eq(g.pastCustomers(L,'t'),[],'too short')
    eq(g.pastCustomers(L,'082111').length,1,'phone match')
    eq(g.setupSteps(true,false,false).filter(x=>!x.done).map(x=>x.id),['staff','hours'],'setup')
    const inv=(st: string,bal: number,paid: number,paidAt: string|null,date: string): any=>({status:st,balance:bal,amountPaid:paid,paidAt,invoiceDate:date})
    eq(g.invoiceTotals([inv('DRAFT',100,0,null,'2026-01-01'),inv('SENT',200,0,null,'2026-02-01'),inv('OVERDUE',300,0,null,'2026-03-01'),inv('PAID',0,500,'2026-04-02','2026-04-01'),inv('PARTIAL',50,50,null,'2026-05-01'),inv('VOID',999,0,null,'2026-06-01')],2026),{outstanding:550,overdue:300,paidThisYear:550,openCount:3},'totals')
    eq(g.durationLabel(90),'1 h 30 min','dur'); eq(g.durationLabel(45),'45 min','dur2')
    const days: any[]=[1,2,3,4,5].map(d=>({weekday:d,openTime:'08:00:00',closeTime:'17:00:00',breakStart:null,breakEnd:null}))
    eq(g.hoursSummary({resourceId:'a',custom:true,days:[...days,{weekday:6,openTime:'08:00:00',closeTime:'13:00:00',breakStart:null,breakEnd:null}]},null,null),'Mon-Fri 08:00-17:00, Sat 08:00-13:00','summary hours')
    eq(g.hoursSummary(undefined,'09:00:00','17:00:00'),'Mon-Sun 09:00-17:00','summary fallback'); eq(g.hoursSummary(undefined,null,null),'No hours set','none')
    eq(g.closureOn([{id:'1',clientId:'c',resourceId:null,resourceName:null,dateFrom:'2026-12-16',dateTo:'2026-12-17',reason:'x'}],'2026-12-17','a')?.id,'1','closure')

  })
})

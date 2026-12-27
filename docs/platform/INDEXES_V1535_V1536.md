# Indexes of V1535 and V1536, before and after

Measured on 27 December 2026 with PostgreSQL 16 on a copy of the schema with made-up rows: 200 companies, one of which holds 40% of the rows. The query is for that large company.
Each figure is the middle of three runs with everything in memory; a page is 8 KB. On a disk that has to be read, the pages count for more than the milliseconds.

| Index | Rows | What it is for | Before | After | Size |
|---|---:|---|---:|---:|---:|
| `idx_clinic_prescriptions_consultation` | 600,000 | Prescriptions of one consultation | 28.6 ms, 11,579 pages | 0.35 ms, 46 pages | 15 MB |
| `idx_fuel_deliveries_tank` | 500,000 | Deliveries from one tank | 37.1 ms, 11,750 pages | 4.05 ms, 607 pages | 3640 kB |
| `idx_fuel_deliveries_site` | 500,000 | Deliveries to one site (also what deleting a site checks) | 42.2 ms, 11,674 pages | 1.15 ms, 216 pages | 3472 kB |
| `idx_event_guests_tier` | 500,000 | Guests with one ticket type (also what deleting a type checks) | 24.8 ms, 10,654 pages | 0.15 ms, 8 pages | 3472 kB |
| `idx_clinic_claims_page` | 400,000 | Claims, first page | 32.8 ms, 6,743 pages | 0.04 ms, 4 pages | 22 MB |
| `idx_hr_overtime_claims_page` | 1,000,000 | Overtime, first page | 71.4 ms, 19,326 pages | 0.05 ms, 5 pages | 56 MB |
| `idx_sc_inventory_page` | 400,000 | Stock, first page | 33.3 ms, 7,367 pages | 0.05 ms, 4 pages | 22 MB |
| `idx_collagency_trust_page` | 1,000,000 | Trust ledger of one client, first page | 23.1 ms, 15,416 pages | 0.07 ms, 6 pages | 82 MB |
| `idx_collagency_debtors_page` | 400,000 | Debtor accounts of one client, first page | 11.5 ms, 8,168 pages | 0.07 ms, 6 pages | 30 MB |
| `idx_time_entries_waiting` | 1,000,000 | Time waiting for approval, first page | 59.6 ms, 18,276 pages | 0.05 ms, 4 pages | 1176 kB |
| `idx_clinic_lab_results_page` | 400,000 | Laboratory results, first page | 30.5 ms, 6,248 pages | 0.05 ms, 4 pages | 22 MB |
| `idx_clinic_payments_page` | 500,000 | Payments this year, first page | 0.2 ms, 150 pages | 0.05 ms, 7 pages | 28 MB |
| `idx_security_shifts_page` | 1,999,988 | Shifts of five weeks, first page | 196.4 ms, 41,481 pages | 0.07 ms, 25 pages | 112 MB |
| `idx_customers_newest` | 300,000 | Leads, newest first, first page | 26.8 ms, 5,548 pages | 0.37 ms, 214 pages | 17 MB |
| `idx_trainprov_learners_page` | 200,000 | Learners, first page | 20.6 ms, 3,730 pages | 0.04 ms, 4 pages | 13 MB |
| `idx_trainprov_enrolments_page` | 250,000 | Learner enrolments, first page | 24.9 ms, 6,674 pages | 0.05 ms, 5 pages | 14 MB |
| `idx_trainprov_applications_page` | 250,000 | Applications, first page | 22.2 ms, 4,904 pages | 0.05 ms, 5 pages | 14 MB |
| `idx_trainprov_funding_page` | 200,000 | Funding, first page | 18.5 ms, 3,961 pages | 0.04 ms, 4 pages | 13 MB |

Two remarks.

- `idx_clinic_payments_page` hardly helps the large practice, which finds its own payments among the newest anyway. It is there for the small one: with 2,500 of the 500,000 payments the same page read 10,243 pages (4 ms in memory) without it, and 7 with it.
- An index on `time_entries (project_id, entry_date, id)` was measured too and left out: a project has some hundreds of entries, and the present index finds them in 0.8 ms.

## With row-level security

Row-level security lets PostgreSQL use a condition inside an index only when the comparison is marked as leaking nothing. Comparing a `timestamp` column with a value that has a time zone is
not marked, and that is how Hibernate sends an `Instant`. 1,029 columns are of that kind. For the application user the shifts of five weeks then took 129 ms and 287,000 pages, with or without the new index.
`ops/db/application-role.sql` therefore marks those twelve comparisons. After that the same query takes 0.05 ms in STRICT and in REPORT mode. The mark belongs to the database server: after a
restore on another server or a major upgrade the file's last block has to be run again.

Searching a word in the middle of a customer's name can no longer use its trigram index, for the same reason. In a company with 120,000 customers it takes 23 ms in place of 5 ms.

## The plans

### idx_clinic_prescriptions_consultation

```sql
select * from clinic_prescriptions where tenant_id='00000000-0000-0000-0000-000000000001' and consultation_id=(select consultation_id from clinic_prescriptions where tenant_id='00000000-0000-0000-0000-000000000001' offset 777 limit 1) order by prescribed_at
```

Before

```
Sort (actual time=29.519..30.525 rows=2 loops=1)
  Sort Key: clinic_prescriptions.prescribed_at
  Sort Method: quicksort  Memory: 25kB
  Buffers: shared hit=425 read=11154 written=114
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.363..0.392 rows=1 loops=1)
          Buffers: shared hit=6 read=32 written=29
          ->  Seq Scan on clinic_prescriptions clinic_prescriptions_1 (actual time=0.011..0.361 rows=778 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Rows Removed by Filter: 1167
                Buffers: shared hit=6 read=32 written=29
  ->  Gather (actual time=0.674..30.459 rows=2 loops=1)
        Params Evaluated: $0
        Buffers: shared hit=422 read=11154 written=114
        ->  Parallel Seq Scan on clinic_prescriptions (actual time=12.756..25.004 rows=1 loops=3)
              Filter: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (consultation_id = $0))
              Rows Removed by Filter: 199999
              Buffers: shared hit=416 read=11122 written=85
  Buffers: shared hit=144
Execution Time: 30.569 ms
```

After `CREATE INDEX idx_clinic_prescriptions_consultation ON clinic_prescriptions (consultation_id)`

```
Sort (actual time=0.326..0.327 rows=2 loops=1)
  Sort Key: clinic_prescriptions.prescribed_at
  Sort Method: quicksort  Memory: 25kB
  Buffers: shared hit=12 read=34
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.292..0.292 rows=1 loops=1)
          Buffers: shared hit=6 read=32
          ->  Seq Scan on clinic_prescriptions clinic_prescriptions_1 (actual time=0.009..0.261 rows=778 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Rows Removed by Filter: 1170
                Buffers: shared hit=6 read=32
  ->  Index Scan using idx_clinic_prescriptions_consultation on clinic_prescriptions (actual time=0.306..0.312 rows=2 loops=1)
        Index Cond: (consultation_id = $0)
        Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=9 read=34
  Buffers: shared hit=161
Execution Time: 0.352 ms
```

### idx_fuel_deliveries_tank

```sql
select * from fuel_deliveries where tenant_id='00000000-0000-0000-0000-000000000001' and deleted_at is null and tank_id=(select tank_id from fuel_deliveries where tenant_id='00000000-0000-0000-0000-000000000001' offset 777 limit 1) order by scheduled_at desc
```

Before

```
Gather Merge (actual time=35.116..36.452 rows=555 loops=1)
  Params Evaluated: $0
  Buffers: shared hit=506 read=11244 written=124
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.470..0.470 rows=1 loops=1)
          Buffers: shared hit=14 read=32 written=32
          ->  Seq Scan on fuel_deliveries fuel_deliveries_1 (actual time=0.010..0.439 rows=778 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Rows Removed by Filter: 1165
                Buffers: shared hit=14 read=32 written=32
  ->  Sort (actual time=31.003..31.025 rows=185 loops=3)
        Sort Key: fuel_deliveries.scheduled_at DESC
        Sort Method: quicksort  Memory: 77kB
        Buffers: shared hit=492 read=11212 written=92
        Worker 0:  Sort Method: quicksort  Memory: 47kB
        Worker 1:  Sort Method: quicksort  Memory: 49kB
        ->  Parallel Seq Scan on fuel_deliveries (actual time=0.151..30.844 rows=185 loops=3)
              Filter: ((deleted_at IS NULL) AND (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (tank_id = $0))
              Rows Removed by Filter: 166482
              Buffers: shared hit=416 read=11212 written=92
  Buffers: shared hit=468
Execution Time: 36.520 ms
```

After `CREATE INDEX idx_fuel_deliveries_tank ON fuel_deliveries (tank_id)`

```
Sort (actual time=3.712..3.742 rows=555 loops=1)
  Sort Key: fuel_deliveries.scheduled_at DESC
  Sort Method: quicksort  Memory: 124kB
  Buffers: shared hit=58 read=549 written=299
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.350..0.351 rows=1 loops=1)
          Buffers: shared hit=18 read=28 written=10
          ->  Seq Scan on fuel_deliveries fuel_deliveries_1 (actual time=0.010..0.320 rows=778 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Rows Removed by Filter: 1170
                Buffers: shared hit=18 read=28 written=10
  ->  Bitmap Heap Scan on fuel_deliveries (actual time=0.451..3.441 rows=555 loops=1)
        Recheck Cond: (tank_id = $0)
        Filter: ((deleted_at IS NULL) AND (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid))
        Heap Blocks: exact=555
        Buffers: shared hit=55 read=549 written=299
        ->  Bitmap Index Scan on idx_fuel_deliveries_tank (actual time=0.407..0.407 rows=555 loops=1)
              Index Cond: (tank_id = $0)
              Buffers: shared hit=19 read=30 written=12
  Buffers: shared hit=478
Execution Time: 3.803 ms
```

### idx_fuel_deliveries_site

```sql
select * from fuel_deliveries where tenant_id='00000000-0000-0000-0000-000000000001' and site_id=(select site_id from fuel_deliveries where tenant_id='00000000-0000-0000-0000-000000000001' offset 777 limit 1)
```

Before

```
Gather (actual time=0.714..41.953 rows=166 loops=1)
  Params Evaluated: $0
  Buffers: shared hit=3227 read=8447 written=10
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.330..0.331 rows=1 loops=1)
          Buffers: shared hit=20 read=26
          ->  Seq Scan on fuel_deliveries fuel_deliveries_1 (actual time=0.007..0.300 rows=778 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Rows Removed by Filter: 1167
                Buffers: shared hit=20 read=26
  ->  Parallel Seq Scan on fuel_deliveries (actual time=0.294..36.388 rows=55 loops=3)
        Filter: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (site_id = $0))
        Rows Removed by Filter: 166611
        Buffers: shared hit=3207 read=8421 written=10
  Buffers: shared hit=453
Execution Time: 41.998 ms
```

After `CREATE INDEX idx_fuel_deliveries_site ON fuel_deliveries (site_id)`

```
Bitmap Heap Scan on fuel_deliveries (actual time=0.375..1.021 rows=167 loops=1)
  Recheck Cond: (site_id = $0)
  Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
  Heap Blocks: exact=167
  Buffers: shared hit=49 read=167
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.339..0.339 rows=1 loops=1)
          Buffers: shared hit=20 read=26
          ->  Seq Scan on fuel_deliveries fuel_deliveries_1 (actual time=0.009..0.309 rows=778 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Rows Removed by Filter: 1164
                Buffers: shared hit=20 read=26
  ->  Bitmap Index Scan on idx_fuel_deliveries_site (actual time=0.359..0.359 rows=167 loops=1)
        Index Cond: (site_id = $0)
        Buffers: shared hit=22 read=27
  Buffers: shared hit=467
Execution Time: 1.062 ms
```

### idx_event_guests_tier

```sql
select count(*) from event_guests where tier_id=(select tier_id from event_guests offset 777 limit 1)
```

Before

```
Finalize Aggregate (actual time=23.176..24.865 rows=1 loops=1)
  Buffers: shared hit=320 read=10334
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.112..0.113 rows=1 loops=1)
          Buffers: shared hit=16
          ->  Seq Scan on event_guests event_guests_1 (actual time=0.005..0.082 rows=778 loops=1)
                Buffers: shared hit=16
  ->  Gather (actual time=23.169..24.858 rows=3 loops=1)
        Params Evaluated: $0
        Buffers: shared hit=320 read=10334
        ->  Partial Aggregate (actual time=20.494..20.495 rows=1 loops=3)
              Buffers: shared hit=304 read=10334
              ->  Parallel Seq Scan on event_guests (actual time=0.100..20.485 rows=56 loops=3)
                    Filter: (tier_id = $0)
                    Rows Removed by Filter: 166611
                    Buffers: shared hit=304 read=10334
  Buffers: shared hit=203
Execution Time: 24.898 ms
```

After `CREATE INDEX idx_event_guests_tier ON event_guests (tier_id)`

```
Aggregate (actual time=0.128..0.129 rows=1 loops=1)
  Buffers: shared hit=8
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.099..0.100 rows=1 loops=1)
          Buffers: shared hit=4
          ->  Index Only Scan using idx_event_guests_tier on event_guests event_guests_1 (actual time=0.024..0.069 rows=778 loops=1)
                Buffers: shared hit=4
  ->  Index Only Scan using idx_event_guests_tier on event_guests (actual time=0.108..0.117 rows=167 loops=1)
        Index Cond: (tier_id = $0)
        Buffers: shared hit=8
  Buffers: shared hit=221
Execution Time: 0.152 ms
```

### idx_clinic_claims_page

```sql
select id from clinic_claims r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.created_at desc limit 25
```

Before

```
Limit (actual time=31.642..32.875 rows=25 loops=1)
  Buffers: shared hit=364 read=6379
  ->  Gather Merge (actual time=31.640..32.872 rows=25 loops=1)
        Buffers: shared hit=364 read=6379
        ->  Sort (actual time=27.714..27.716 rows=21 loops=3)
              Sort Key: created_at DESC
              Sort Method: top-N heapsort  Memory: 26kB
              Buffers: shared hit=364 read=6379
              Worker 0:  Sort Method: top-N heapsort  Memory: 26kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 26kB
              ->  Parallel Seq Scan on clinic_claims r (actual time=0.019..23.302 rows=53333 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 80000
                    Buffers: shared hit=288 read=6379
  Buffers: shared hit=138
Execution Time: 32.901 ms
```

After `CREATE INDEX idx_clinic_claims_page ON clinic_claims (tenant_id, created_at, id)`

```
Limit (actual time=0.020..0.025 rows=25 loops=1)
  Buffers: shared hit=4
  ->  Index Only Scan Backward using idx_clinic_claims_page on clinic_claims r (actual time=0.019..0.023 rows=25 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=4
  Buffers: shared hit=163
Execution Time: 0.039 ms
```

### idx_hr_overtime_claims_page

```sql
select r.id from hr_overtime_claims r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.work_date desc, r.id desc limit 51
```

Before

```
Limit (actual time=69.009..71.116 rows=51 loops=1)
  Buffers: shared hit=384 read=18942
  ->  Gather Merge (actual time=69.007..71.110 rows=51 loops=1)
        Buffers: shared hit=384 read=18942
        ->  Sort (actual time=64.951..64.953 rows=39 loops=3)
              Sort Key: work_date DESC, id DESC
              Sort Method: top-N heapsort  Memory: 30kB
              Buffers: shared hit=384 read=18942
              Worker 0:  Sort Method: top-N heapsort  Memory: 31kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 31kB
              ->  Parallel Seq Scan on hr_overtime_claims r (actual time=0.020..49.890 rows=133333 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 200000
                    Buffers: shared hit=288 read=18942
  Buffers: shared hit=148
Execution Time: 71.146 ms
```

After `CREATE INDEX idx_hr_overtime_claims_page ON hr_overtime_claims (tenant_id, work_date, id)`

```
Limit (actual time=0.026..0.047 rows=51 loops=1)
  Buffers: shared hit=5
  ->  Index Only Scan Backward using idx_hr_overtime_claims_page on hr_overtime_claims r (actual time=0.026..0.042 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=5
  Buffers: shared hit=166
Execution Time: 0.062 ms
```

### idx_sc_inventory_page

```sql
select r.id from sc_inventory r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.created_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=33.176..33.250 rows=51 loops=1)
  Buffers: shared hit=382 read=6985
  ->  Gather Merge (actual time=33.175..33.244 rows=51 loops=1)
        Buffers: shared hit=382 read=6985
        ->  Sort (actual time=28.630..28.633 rows=38 loops=3)
              Sort Key: created_at DESC, id DESC
              Sort Method: top-N heapsort  Memory: 28kB
              Buffers: shared hit=382 read=6985
              Worker 0:  Sort Method: top-N heapsort  Memory: 29kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 29kB
              ->  Parallel Seq Scan on sc_inventory r (actual time=0.022..20.070 rows=53333 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 80000
                    Buffers: shared hit=288 read=6985
  Buffers: shared hit=148
Execution Time: 33.280 ms
```

After `CREATE INDEX idx_sc_inventory_page ON sc_inventory (tenant_id, created_at, id)`

```
Limit (actual time=0.024..0.033 rows=51 loops=1)
  Buffers: shared hit=4
  ->  Index Only Scan Backward using idx_sc_inventory_page on sc_inventory r (actual time=0.023..0.028 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=4
  Buffers: shared hit=173
Execution Time: 0.048 ms
```

### idx_collagency_trust_page

```sql
select r.id from collagency_trust_transactions r where r.tenant_id='00000000-0000-0000-0000-000000000001' and r.client_id=(select client_id from collagency_trust_transactions where tenant_id='00000000-0000-0000-0000-000000000001' limit 1) order by r.transaction_date desc, r.created_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=23.027..23.035 rows=51 loops=1)
  Buffers: shared hit=15416
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.006..0.007 rows=1 loops=1)
          Buffers: shared hit=1
          ->  Seq Scan on collagency_trust_transactions (actual time=0.006..0.006 rows=1 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Buffers: shared hit=1
  ->  Sort (actual time=23.026..23.028 rows=51 loops=1)
        Sort Key: r.transaction_date DESC, r.created_at DESC, r.id DESC
        Sort Method: top-N heapsort  Memory: 31kB
        Buffers: shared hit=15416
        ->  Bitmap Heap Scan on collagency_trust_transactions r (actual time=3.004..20.762 rows=25000 loops=1)
              Recheck Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (client_id = $0))
              Heap Blocks: exact=15384
              Buffers: shared hit=15407
              ->  Bitmap Index Scan on idx_collagency_trust_client (actual time=1.476..1.476 rows=25000 loops=1)
                    Index Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (client_id = $0))
                    Buffers: shared hit=23
  Buffers: shared hit=155
Execution Time: 23.073 ms
```

After `CREATE INDEX idx_collagency_trust_page ON collagency_trust_transactions (tenant_id, client_id, transaction_date, created_at, id)`

```
Limit (actual time=0.033..0.042 rows=51 loops=1)
  Buffers: shared hit=6
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.006..0.006 rows=1 loops=1)
          Buffers: shared hit=1
          ->  Seq Scan on collagency_trust_transactions (actual time=0.006..0.006 rows=1 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Buffers: shared hit=1
  ->  Index Only Scan Backward using idx_collagency_trust_page on collagency_trust_transactions r (actual time=0.032..0.037 rows=51 loops=1)
        Index Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (client_id = $0))
        Buffers: shared hit=6
  Buffers: shared hit=183
Execution Time: 0.064 ms
```

### idx_collagency_debtors_page

```sql
select r.id from collagency_debtor_accounts r where r.tenant_id='00000000-0000-0000-0000-000000000001' and r.client_id=(select client_id from collagency_debtor_accounts where tenant_id='00000000-0000-0000-0000-000000000001' limit 1) and r.deleted_at is null order by r.placed_date desc, r.id desc limit 51
```

Before

```
Limit (actual time=11.465..11.473 rows=51 loops=1)
  Buffers: shared hit=8168
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.009..0.010 rows=1 loops=1)
          Buffers: shared hit=1
          ->  Seq Scan on collagency_debtor_accounts (actual time=0.009..0.009 rows=1 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Buffers: shared hit=1
  ->  Sort (actual time=11.464..11.467 rows=51 loops=1)
        Sort Key: r.placed_date DESC, r.id DESC
        Sort Method: top-N heapsort  Memory: 31kB
        Buffers: shared hit=8168
        ->  Bitmap Heap Scan on collagency_debtor_accounts r (actual time=1.462..10.592 rows=10000 loops=1)
              Recheck Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (client_id = $0) AND (deleted_at IS NULL))
              Heap Blocks: exact=8151
              Buffers: shared hit=8162
              ->  Bitmap Index Scan on idx_collagency_debtors_client (actual time=0.696..0.697 rows=10000 loops=1)
                    Index Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (client_id = $0))
                    Buffers: shared hit=11
  Buffers: shared hit=186
Execution Time: 11.504 ms
```

After `CREATE INDEX idx_collagency_debtors_page ON collagency_debtor_accounts (tenant_id, client_id, placed_date, id) WHERE deleted_at IS NULL`

```
Limit (actual time=0.027..0.042 rows=51 loops=1)
  Buffers: shared hit=6
  InitPlan 1 (returns $0)
    ->  Limit (actual time=0.009..0.009 rows=1 loops=1)
          Buffers: shared hit=1
          ->  Seq Scan on collagency_debtor_accounts (actual time=0.008..0.009 rows=1 loops=1)
                Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                Buffers: shared hit=1
  ->  Index Only Scan Backward using idx_collagency_debtors_page on collagency_debtor_accounts r (actual time=0.027..0.038 rows=51 loops=1)
        Index Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (client_id = $0))
        Buffers: shared hit=6
  Buffers: shared hit=214
Execution Time: 0.064 ms
```

### idx_time_entries_waiting

```sql
select r.id from time_entries r where r.tenant_id='00000000-0000-0000-0000-000000000001' and r.status='SUBMITTED' order by r.entry_date, r.id limit 51
```

Before

```
Limit (actual time=56.982..59.186 rows=51 loops=1)
  Buffers: shared hit=978 read=17298
  ->  Gather Merge (actual time=56.981..59.180 rows=51 loops=1)
        Buffers: shared hit=978 read=17298
        ->  Sort (actual time=54.322..54.324 rows=38 loops=3)
              Sort Key: entry_date, id
              Sort Method: top-N heapsort  Memory: 31kB
              Buffers: shared hit=978 read=17298
              Worker 0:  Sort Method: top-N heapsort  Memory: 31kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 31kB
              ->  Parallel Seq Scan on time_entries r (actual time=0.019..50.921 rows=6667 loops=3)
                    Filter: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND ((status)::text = 'SUBMITTED'::text))
                    Rows Removed by Filter: 326667
                    Buffers: shared hit=884 read=17298
  Buffers: shared hit=169
Execution Time: 59.233 ms
```

After `CREATE INDEX idx_time_entries_waiting ON time_entries (tenant_id, entry_date, id) WHERE status = 'SUBMITTED'`

```
Limit (actual time=0.021..0.032 rows=51 loops=1)
  Buffers: shared hit=4
  ->  Index Only Scan using idx_time_entries_waiting on time_entries r (actual time=0.020..0.027 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=4
  Buffers: shared hit=189
Execution Time: 0.046 ms
```

### idx_clinic_lab_results_page

```sql
select r.id from clinic_lab_results r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.received_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=30.117..30.311 rows=51 loops=1)
  Buffers: shared hit=382 read=5866
  ->  Gather Merge (actual time=30.116..30.305 rows=51 loops=1)
        Buffers: shared hit=382 read=5866
        ->  Sort (actual time=24.844..24.847 rows=38 loops=3)
              Sort Key: received_at DESC, id DESC
              Sort Method: top-N heapsort  Memory: 28kB
              Buffers: shared hit=382 read=5866
              Worker 0:  Sort Method: top-N heapsort  Memory: 28kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 28kB
              ->  Parallel Seq Scan on clinic_lab_results r (actual time=0.020..19.780 rows=53333 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 80000
                    Buffers: shared hit=288 read=5866
  Buffers: shared hit=165
Execution Time: 30.340 ms
```

After `CREATE INDEX idx_clinic_lab_results_page ON clinic_lab_results (tenant_id, received_at, id)`

```
Limit (actual time=0.022..0.030 rows=51 loops=1)
  Buffers: shared hit=4
  ->  Index Only Scan Backward using idx_clinic_lab_results_page on clinic_lab_results r (actual time=0.021..0.026 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=4
  Buffers: shared hit=185
Execution Time: 0.047 ms
```

### idx_clinic_payments_page

```sql
select r.id from clinic_payments r where r.tenant_id='00000000-0000-0000-0000-000000000001' and r.recorded_at>=now()-interval '360 days' and r.recorded_at<now()+interval '1 day' order by r.recorded_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=0.156..0.221 rows=51 loops=1)
  Buffers: shared hit=150
  ->  Incremental Sort (actual time=0.155..0.216 rows=51 loops=1)
        Sort Key: recorded_at DESC, id DESC
        Presorted Key: recorded_at
        Full-sort Groups: 2  Sort Method: quicksort  Average Memory: 27kB  Peak Memory: 27kB
        Buffers: shared hit=150
        ->  Index Scan using idx_clinic_payments_recorded on clinic_payments r (actual time=0.040..0.185 rows=52 loops=1)
              Index Cond: ((recorded_at >= (now() - '360 days'::interval)) AND (recorded_at < (now() + '1 day'::interval)))
              Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
              Rows Removed by Filter: 83
              Buffers: shared hit=141
  Buffers: shared hit=146
Execution Time: 0.243 ms
```

After `CREATE INDEX idx_clinic_payments_page ON clinic_payments (tenant_id, recorded_at, id)`

```
Limit (actual time=0.025..0.034 rows=51 loops=1)
  Buffers: shared hit=7
  ->  Index Only Scan Backward using idx_clinic_payments_page on clinic_payments r (actual time=0.024..0.029 rows=51 loops=1)
        Index Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (recorded_at >= (now() - '360 days'::interval)) AND (recorded_at < (now() + '1 day'::interval)))
        Buffers: shared hit=7
  Buffers: shared hit=168
Execution Time: 0.049 ms
```

### idx_security_shifts_page

```sql
select r.id from security_shifts r where r.tenant_id='00000000-0000-0000-0000-000000000001' and r.deleted_at is null and r.start_at>=now()-interval '60 days' and r.start_at<now()-interval '25 days' order by r.start_at, r.id limit 51
```

Before

```
Limit (actual time=189.506..193.714 rows=51 loops=1)
  Buffers: shared hit=32 read=41449
  ->  Gather Merge (actual time=189.504..193.708 rows=51 loops=1)
        Buffers: shared hit=32 read=41449
        ->  Sort (actual time=187.475..187.480 rows=39 loops=3)
              Sort Key: start_at, id
              Sort Method: top-N heapsort  Memory: 31kB
              Buffers: shared hit=32 read=41449
              Worker 0:  Sort Method: top-N heapsort  Memory: 31kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 30kB
              ->  Parallel Bitmap Heap Scan on security_shifts r (actual time=21.321..186.586 rows=8525 loops=3)
                    Recheck Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (deleted_at IS NULL))
                    Filter: ((start_at >= (now() - '60 days'::interval)) AND (start_at < (now() - '25 days'::interval)))
                    Rows Removed by Filter: 258142
                    Heap Blocks: exact=18429
                    Buffers: shared read=41449
                    ->  Bitmap Index Scan on idx_shifts_tenant (actual time=16.778..16.778 rows=800000 loops=1)
                          Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                          Buffers: shared read=632
  Buffers: shared hit=186 read=29
Execution Time: 193.753 ms
```

After `CREATE INDEX idx_security_shifts_page ON security_shifts (tenant_id, start_at, id) WHERE deleted_at IS NULL`

```
Limit (actual time=0.036..0.052 rows=51 loops=1)
  Buffers: shared hit=25
  ->  Index Only Scan using idx_security_shifts_page on security_shifts r (actual time=0.035..0.047 rows=51 loops=1)
        Index Cond: ((tenant_id = '00000000-0000-0000-0000-000000000001'::uuid) AND (start_at >= (now() - '60 days'::interval)) AND (start_at < (now() - '25 days'::interval)))
        Buffers: shared hit=25
  Buffers: shared hit=235
Execution Time: 0.069 ms
```

### idx_customers_newest

```sql
select r.id from customers r where r.tenant_id='00000000-0000-0000-0000-000000000001' and r.deleted_at is null and (r.customer_type='LEAD' or r.pipeline_stage is not null) order by r.created_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=25.232..26.760 rows=51 loops=1)
  Buffers: shared hit=382 read=5166
  ->  Gather Merge (actual time=25.231..26.753 rows=51 loops=1)
        Buffers: shared hit=382 read=5166
        ->  Sort (actual time=21.823..21.827 rows=37 loops=3)
              Sort Key: created_at DESC, id DESC
              Sort Method: top-N heapsort  Memory: 29kB
              Buffers: shared hit=382 read=5166
              Worker 0:  Sort Method: top-N heapsort  Memory: 31kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 31kB
              ->  Parallel Seq Scan on customers r (actual time=0.024..20.911 rows=10000 loops=3)
                    Filter: ((deleted_at IS NULL) AND (((customer_type)::text = 'LEAD'::text) OR (pipeline_stage IS NOT NULL)) AND (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid))
                    Rows Removed by Filter: 90000
                    Buffers: shared hit=288 read=5166
  Buffers: shared hit=253
Execution Time: 26.792 ms
```

After `CREATE INDEX idx_customers_newest ON customers (tenant_id, created_at, id) WHERE deleted_at IS NULL`

```
Limit (actual time=0.049..0.352 rows=51 loops=1)
  Buffers: shared hit=214
  ->  Index Scan Backward using idx_customers_newest on customers r (actual time=0.049..0.347 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Filter: (((customer_type)::text = 'LEAD'::text) OR (pipeline_stage IS NOT NULL))
        Rows Removed by Filter: 156
        Buffers: shared hit=214
  Buffers: shared hit=278
Execution Time: 0.369 ms
```

### idx_trainprov_learners_page

```sql
select r.id from trainprov_learners r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.surname, r.first_names, r.id limit 51
```

Before

```
Limit (actual time=19.434..20.584 rows=51 loops=1)
  Buffers: shared hit=3730
  ->  Gather Merge (actual time=19.433..20.578 rows=51 loops=1)
        Buffers: shared hit=3730
        ->  Sort (actual time=14.222..14.224 rows=40 loops=3)
              Sort Key: surname, first_names, id
              Sort Method: top-N heapsort  Memory: 31kB
              Buffers: shared hit=3730
              Worker 0:  Sort Method: top-N heapsort  Memory: 31kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 30kB
              ->  Parallel Seq Scan on trainprov_learners r (actual time=0.009..8.557 rows=26667 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 40000
                    Buffers: shared hit=3636
  Buffers: shared hit=217
Execution Time: 20.617 ms
```

After `CREATE INDEX idx_trainprov_learners_page ON trainprov_learners (tenant_id, surname, first_names, id)`

```
Limit (actual time=0.019..0.028 rows=51 loops=1)
  Buffers: shared hit=4
  ->  Index Only Scan using idx_trainprov_learners_page on trainprov_learners r (actual time=0.018..0.023 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=4
  Buffers: shared hit=236
Execution Time: 0.043 ms
```

### idx_trainprov_enrolments_page

```sql
select r.id from trainprov_learner_enrolments r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.created_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=23.556..24.870 rows=51 loops=1)
  Buffers: shared hit=384 read=6290
  ->  Gather Merge (actual time=23.555..24.864 rows=51 loops=1)
        Buffers: shared hit=384 read=6290
        ->  Sort (actual time=20.449..20.452 rows=39 loops=3)
              Sort Key: created_at DESC, id DESC
              Sort Method: top-N heapsort  Memory: 28kB
              Buffers: shared hit=384 read=6290
              Worker 0:  Sort Method: top-N heapsort  Memory: 31kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 31kB
              ->  Parallel Seq Scan on trainprov_learner_enrolments r (actual time=0.021..16.294 rows=33333 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 50000
                    Buffers: shared hit=288 read=6290
  Buffers: shared hit=187
Execution Time: 24.900 ms
```

After `CREATE INDEX idx_trainprov_enrolments_page ON trainprov_learner_enrolments (tenant_id, created_at, id)`

```
Limit (actual time=0.021..0.035 rows=51 loops=1)
  Buffers: shared hit=5
  ->  Index Only Scan Backward using idx_trainprov_enrolments_page on trainprov_learner_enrolments r (actual time=0.020..0.030 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=5
  Buffers: shared hit=213
Execution Time: 0.048 ms
```

### idx_trainprov_applications_page

```sql
select r.id from trainprov_learner_applications r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.created_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=20.343..21.767 rows=51 loops=1)
  Buffers: shared hit=384 read=4520
  ->  Gather Merge (actual time=20.342..21.762 rows=51 loops=1)
        Buffers: shared hit=384 read=4520
        ->  Sort (actual time=16.021..16.024 rows=39 loops=3)
              Sort Key: created_at DESC, id DESC
              Sort Method: top-N heapsort  Memory: 28kB
              Buffers: shared hit=384 read=4520
              Worker 0:  Sort Method: top-N heapsort  Memory: 28kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 28kB
              ->  Parallel Seq Scan on trainprov_learner_applications r (actual time=0.018..11.810 rows=33333 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 50000
                    Buffers: shared hit=288 read=4520
  Buffers: shared hit=170
Execution Time: 21.797 ms
```

After `CREATE INDEX idx_trainprov_applications_page ON trainprov_learner_applications (tenant_id, created_at, id)`

```
Limit (actual time=0.018..0.031 rows=51 loops=1)
  Buffers: shared hit=5
  ->  Index Only Scan Backward using idx_trainprov_applications_page on trainprov_learner_applications r (actual time=0.017..0.026 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=5
  Buffers: shared hit=195
Execution Time: 0.045 ms
```

### idx_trainprov_funding_page

```sql
select r.id from trainprov_enrolment_funding r where r.tenant_id='00000000-0000-0000-0000-000000000001' order by r.funded_from desc, r.created_at desc, r.id desc limit 51
```

Before

```
Limit (actual time=17.776..18.477 rows=51 loops=1)
  Buffers: shared hit=3961
  ->  Gather Merge (actual time=17.775..18.471 rows=51 loops=1)
        Buffers: shared hit=3961
        ->  Sort (actual time=13.404..13.406 rows=40 loops=3)
              Sort Key: funded_from DESC, created_at DESC, id DESC
              Sort Method: top-N heapsort  Memory: 30kB
              Buffers: shared hit=3961
              Worker 0:  Sort Method: top-N heapsort  Memory: 31kB
              Worker 1:  Sort Method: top-N heapsort  Memory: 30kB
              ->  Parallel Seq Scan on trainprov_enrolment_funding r (actual time=0.008..7.865 rows=26667 loops=3)
                    Filter: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
                    Rows Removed by Filter: 40000
                    Buffers: shared hit=3847
  Buffers: shared hit=153
Execution Time: 18.511 ms
```

After `CREATE INDEX idx_trainprov_funding_page ON trainprov_enrolment_funding (tenant_id, funded_from, created_at, id)`

```
Limit (actual time=0.018..0.026 rows=51 loops=1)
  Buffers: shared hit=4
  ->  Index Only Scan Backward using idx_trainprov_funding_page on trainprov_enrolment_funding r (actual time=0.017..0.022 rows=51 loops=1)
        Index Cond: (tenant_id = '00000000-0000-0000-0000-000000000001'::uuid)
        Buffers: shared hit=4
  Buffers: shared hit=182
Execution Time: 0.040 ms
```


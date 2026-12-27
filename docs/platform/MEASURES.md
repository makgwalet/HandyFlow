# Measures, home page and reports

A measure answers one question that somebody acts on. Each module writes its own in a `shared.MeasureSource` (`FuelMeasures`, `HrMeasures`, `InvoicingMeasures`, `AccountingMeasures`); the `measures` module does the rest.

## A definition

Question, source, how it is counted, unit, whom it covers, the rights it needs, the columns of its list and the page of the module. `Measure.problems()` stops the start of the server when one of them is missing.

There is one query: the records. The figure is the sum over exactly those records, so the figure and the list cannot disagree. A second query, `recorded`, says whether there was anything to count: without it the answer is "No data yet", never zero.

## The 24 measures

| Module | Daily work | Money | Management | Compliance |
|---|---|---|---|---|
| Fuel | Loads late; tank days of cover | Margin a litre | Loss and gain | Unexplained load differences; permits expiring |
| HR | Leave awaiting approval | Payroll cost | Staff turnover; sick days | EMP201 due; work permits expiring |
| Invoicing (our proposal) | Overdue invoices; waiting for approval; quotes waiting | Sales | Days to get paid | Credit notes and write-offs |
| Accounting | Unmatched bank lines | Lowest cash in 13 weeks; owed by customers | Profit against budget | VAT due; periods left open |

## Who sees what

* Rights: `Catalogue.require`. Names in HR need a right to see every employee, pay needs a compensation right.
* Branches: Fuel by depot, Invoicing and "Owed by customers" by branch. The other Accounting measures and all of HR have no branch in their records. They cover the whole company and are **not shown** to somebody whose role is for some branches.
* HandyFlow support sees no HR measures.

## Home page

The own page, else the default of the roles (`home_layouts`), else the usual order. At most six tiles. A layout only chooses; rights are asked for each time.

## Reports

Up to 5 000 records and 10 seconds: at once. Otherwise `202`, made by `Reports.makeNext`, with a notice when it is ready. Files are removed after seven days. Rights and branches are read again when the file is made and when it is downloaded. Schedules make one file for each person and read each person's rights at every run.

## Daily sums (V1538)

For `fuel.margin`, `invoicing.sales`, `accounting.profit` and `accounting.vat-due`, once a company has 5 000 records. Triggers mark the days in which something changed (`measure_touched`), in the same transaction. Marked days and today are read from the records. The marks are cleared by `DailySums.keep`, every ten minutes and each night. To make the sums of a company again: `DELETE FROM measure_ranges WHERE tenant_id = …`; until the next night the records are read.

## A new measure

1. Add it to the module's `MeasureSource`, with `row_id, day, place, part, a, b, link` in its query.
2. Heavy: add the table to the triggers of a new migration, with every column that the query uses.
3. `MeasuresIntegrationTest` checks it against its list; add a figure worked out by hand.

-- The Chart of accounts screen used to offer the type "Income" while everything else in Bookkeeping (the standard chart, chart import,
-- year end) uses "Revenue", so an income account added from the screen was skipped by year end and would be by reports.
-- Read "Income" as Revenue, as the screen and the server now do.
UPDATE bk_accounts SET account_type = 'REVENUE' WHERE account_type = 'INCOME';

-- Make spreadsheet creation dates user-provided.

IF EXISTS (
    SELECT 1
    FROM sys.default_constraints
    WHERE name = 'DF_spreadsheet_date_add'
      AND parent_object_id = OBJECT_ID('dbo.spreadsheet')
)
BEGIN
    ALTER TABLE dbo.spreadsheet
        DROP CONSTRAINT DF_spreadsheet_date_add;
END;
GO
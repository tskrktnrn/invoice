CREATE LOGIN invoice_user
WITH PASSWORD = 'invoice_pwd_2022',
     CHECK_POLICY = ON;

USE invoice_db;
 
CREATE USER invoice_user FOR LOGIN invoice_user;
 
ALTER ROLE db_owner ADD MEMBER invoice_user;
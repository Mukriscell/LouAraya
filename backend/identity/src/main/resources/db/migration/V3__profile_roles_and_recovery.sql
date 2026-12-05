ALTER TABLE profiles ADD COLUMN role_eft varchar(20);
UPDATE profiles SET role_eft = role;
ALTER TABLE profiles ALTER COLUMN role_eft SET NOT NULL;
ALTER TABLE profiles ADD CONSTRAINT profiles_role_allowed
    CHECK (role_eft IN ('CLIENT', 'ADMIN', 'CATALOG_MANAGER', 'STOCK_MANAGER'));
ALTER TABLE profiles DROP COLUMN role;
ALTER TABLE profiles RENAME COLUMN role_eft TO role;

ALTER TABLE profiles ADD COLUMN recovery_code_hash char(64);
CREATE INDEX sessions_profile ON sessions (profile_id);

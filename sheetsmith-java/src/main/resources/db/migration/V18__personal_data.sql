-- Whether columns that look like data about people are kept from a cloud model by themselves. On, so
-- that moving an instance from a local model to a cloud one does not start sending them unnoticed.
alter table data_access_settings add column hide_personal_data boolean not null default true;

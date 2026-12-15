-- What the person lets the model read of one document: how much, and which columns not at all.
alter table document_sessions add column data_mode varchar(20) not null default 'FULL';
alter table document_sessions add column hidden_columns text;
alter table document_sessions add column access_changed_at timestamp;

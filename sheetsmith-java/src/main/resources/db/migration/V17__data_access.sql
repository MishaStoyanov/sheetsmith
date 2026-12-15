-- How much of a document's data the model may be given: one answer for the whole instance, set by
-- an administrator. One row, as with the storage settings.
--
-- narrowed_at is when less was last allowed. Chat answers from before it are not shown to the model
-- again, since they may repeat what it may no longer read.
create table data_access_settings
(
    id          smallint primary key default 1 check (id = 1),
    data_mode   varchar(20) not null default 'FULL',
    narrowed_at timestamp
);

insert into data_access_settings (id) values (1);

-- Columns the person working on a document keeps from the model, on top of that.
alter table document_sessions add column hidden_columns text;
alter table document_sessions add column access_changed_at timestamp;

-- Who can come in, and to which accounts.
create table person (
    username       text primary key,
    password_hash  text not null,
    name           text not null,
    role           text not null check (role in ('CUSTOMER', 'OPERATOR'))
);

create table person_account (
    username  text not null references person,
    iban      text not null references account,
    primary key (username, iban)
);

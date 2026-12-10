create table t_nway (
    pk_id bigint primary key,
    p_boolean boolean,
    p_byte tinyint,
    p_short smallint,
    p_int int,
    p_long bigint,
    p_float real,
    p_double double,
    p_byte_arr varbinary(4000),
    w_boolean boolean,
    w_byte tinyint,
    w_short smallint,
    w_int int,
    w_long bigint,
    w_float real,
    w_double double,
    string varchar(255),
    util_date timestamp,
    sql_date date,
    c_timestamp timestamp,
    c_clob clob,
    b_blob blob,
    local_date date,
    local_date_time timestamp,
    bigDecimal decimal(19, 4),
    del_flag boolean default false
);

create table t_nway_mv (
    id bigint primary key,
    fk bigint,
    mv varchar(255),
    idx int
);

create table t_nway_mv2 (
    pk_id_mv2 bigint primary key,
    fk bigint,
    mv2 varchar(255),
    idx int
);

create table t_nway_mvc (
    id bigint primary key,
    pk_id bigint,
    foreign_key bigint,
    mv3 varchar(255),
    seq int
);

create table t_user (
    id bigint primary key,
    name varchar(64),
    age int,
    email varchar(128),
    status int,
    score decimal(10, 2),
    created_at timestamp,
    version int,
    del_flag boolean default false
);

create table t_user_tag (
    id bigint primary key,
    fk bigint,
    tag varchar(64),
    idx int
);

create table t_user_ext (
    id bigint primary key,
    fk bigint,
    ext_val varchar(64),
    idx int
);

create table t_computer (
    id int primary key,
    brand varchar(64),
    model varchar(64),
    price float,
    mainframe_id int,
    monitor_id int,
    mouse_id int,
    keyboard_id int,
    production_date timestamp,
    photo varbinary(4000)
);

create table t_monitor (
    id int primary key,
    brand varchar(64),
    max_resolution varchar(64),
    model varchar(64),
    photo varbinary(4000),
    price real,
    production_date timestamp,
    type int
);

create table t_mainframe (
    id int primary key,
    brand varchar(64),
    model varchar(64),
    photo varbinary(4000),
    price real,
    production_date timestamp,
    type int
);

create table t_keyboard (
    id int primary key,
    brand varchar(64),
    color varchar(64),
    interface_type int,
    is_wireless boolean,
    model varchar(64),
    price real,
    production_date timestamp,
    type int,
    photo varbinary(4000)
);

create table t_mouse (
    id int primary key,
    brand varchar(64),
    color varchar(64),
    is_wireless boolean,
    model varchar(64),
    price real,
    production_date timestamp,
    type int,
    photo varbinary(4000)
);

create table t_software (
    id int primary key,
    name varchar(64),
    file_size bigint,
    vender varchar(64),
    version varchar(64)
);

create table t_computer_user (
    pk_id int primary key,
    foreign_key int,
    user varchar(64),
    idx int
);

create table t_computer_software (
    computer_id int,
    software_id int
);

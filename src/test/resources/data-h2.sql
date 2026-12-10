insert into t_nway (
    pk_id, p_boolean, p_byte, p_short, p_int, p_long, p_float, p_double,
    p_byte_arr, w_boolean, w_byte, w_short, w_int, w_long, w_float, w_double,
    string, util_date, sql_date, c_timestamp, local_date, local_date_time,
    bigDecimal, del_flag
) values
(1, true, 1, 1, 101, 1001, 1.5, 10.25, X'0102', true, 1, 1, 1, 2001, 2.5, 20.25,
 'seed-1', timestamp '2026-01-01 10:00:00', date '2026-01-01', timestamp '2026-01-01 10:00:00',
 date '2026-01-01', timestamp '2026-01-01 10:00:00', 11.11, false),
(2, false, 2, 2, 102, 1002, 2.5, 20.25, X'0203', false, 2, 2, 2, 2002, 3.5, 30.25,
 'seed-2', timestamp '2026-01-02 10:00:00', date '2026-01-02', timestamp '2026-01-02 10:00:00',
 date '2026-01-02', timestamp '2026-01-02 10:00:00', 22.22, false),
(3, true, 3, 3, 103, 1003, 3.5, 30.25, X'0304', true, 3, 3, 3, 2003, 4.5, 40.25,
 'seed-3', timestamp '2026-01-03 10:00:00', date '2026-01-03', timestamp '2026-01-03 10:00:00',
 date '2026-01-03', timestamp '2026-01-03 10:00:00', 33.33, false),
(4, false, 4, 4, 104, 1004, 4.5, 40.25, X'0405', false, 4, 4, 4, 2004, 5.5, 50.25,
 'seed-4', timestamp '2026-01-04 10:00:00', date '2026-01-04', timestamp '2026-01-04 10:00:00',
 date '2026-01-04', timestamp '2026-01-04 10:00:00', 44.44, false),
(5, true, 5, 5, 105, 1005, 5.5, 50.25, X'0506', true, 5, 5, 5, 2005, 6.5, 60.25,
 'seed-5', timestamp '2026-01-05 10:00:00', date '2026-01-05', timestamp '2026-01-05 10:00:00',
 date '2026-01-05', timestamp '2026-01-05 10:00:00', 55.55, false),
(6, false, 6, 6, 106, 1006, 6.5, 60.25, X'0607', false, 6, 6, 6, 2006, 7.5, 70.25,
 'seed-6', timestamp '2026-01-06 10:00:00', null, timestamp '2026-01-06 10:00:00',
 date '2026-01-06', timestamp '2026-01-06 10:00:00', 66.66, false);

insert into t_nway_mv (id, fk, mv, idx) values
(9001, 1, 'mv-1-a', 1),
(9002, 1, 'mv-1-b', 2),
(9003, 2, 'mv-2-a', 1);

insert into t_nway_mv2 (pk_id_mv2, fk, mv2, idx) values
(9101, 1, 'mv2-1-a', 1),
(9102, 1, 'mv2-1-b', 2),
(9103, 2, 'mv2-2-a', 1);

insert into t_nway_mvc (id, pk_id, foreign_key, mv3, seq) values
(9201, 1, 1, 'mv3-1-a', 1),
(9202, 1, 1, 'mv3-1-b', 2),
(9203, 2, 2, 'mv3-2-a', 1);

insert into t_monitor (id, brand, max_resolution, model, photo, price, production_date, type) values
(1, 'AOC', '1920*1080', 'M-1', null, 100.5, timestamp '2026-01-01 10:00:00', 1),
(2, 'AOC', '1920*1080', 'M-2', null, 101.5, timestamp '2026-01-01 10:00:00', 1),
(3, 'DELL', '2560*1440', 'M-3', null, 102.5, timestamp '2026-01-01 10:00:00', 0),
(4, 'DELL', '2560*1440', 'M-4', null, 103.5, timestamp '2026-01-01 10:00:00', 0),
(5, 'HP', '3840*2160', 'M-5', null, 104.5, timestamp '2026-01-01 10:00:00', 1),
(6, 'HP', '3840*2160', 'M-6', null, 105.5, timestamp '2026-01-01 10:00:00', 1),
(7, 'AUSU', '1920*1080', 'M-7', null, 106.5, timestamp '2026-01-01 10:00:00', 0),
(8, 'AUSU', '1920*1080', 'M-8', null, 107.5, timestamp '2026-01-01 10:00:00', 0),
(9, 'SAMSUNG', '2560*1440', 'M-9', null, 108.5, timestamp '2026-01-01 10:00:00', 1),
(10, 'SAMSUNG', '2560*1440', 'M-10', null, 109.5, timestamp '2026-01-01 10:00:00', 1);

insert into t_mainframe (id, brand, model, photo, price, production_date, type) values
(1, 'GIGABYTE', 'B660-1', null, 200.5, timestamp '2026-01-01 10:00:00', 1),
(2, 'GIGABYTE', 'B660-2', null, 201.5, timestamp '2026-01-01 10:00:00', 1),
(3, 'ASUS', 'Z790-3', null, 202.5, timestamp '2026-01-01 10:00:00', 0),
(4, 'ASUS', 'Z790-4', null, 203.5, timestamp '2026-01-01 10:00:00', 0),
(5, 'MSI', 'B760-5', null, 204.5, timestamp '2026-01-01 10:00:00', 1),
(6, 'MSI', 'B760-6', null, 205.5, timestamp '2026-01-01 10:00:00', 1),
(7, 'GIGABYTE', 'B660-7', null, 206.5, timestamp '2026-01-01 10:00:00', 0),
(8, 'GIGABYTE', 'B660-8', null, 207.5, timestamp '2026-01-01 10:00:00', 0),
(9, 'ASUS', 'Z790-9', null, 208.5, timestamp '2026-01-01 10:00:00', 1),
(10, 'ASUS', 'Z790-10', null, 209.5, timestamp '2026-01-01 10:00:00', 1);

insert into t_keyboard (id, brand, color, interface_type, is_wireless, model, price, production_date, type, photo) values
(1, 'DELL', 'black', 1, false, 'K-1', 50.5, timestamp '2026-01-01 10:00:00', 1, null),
(2, 'DELL', 'white', 1, false, 'K-2', 51.5, timestamp '2026-01-01 10:00:00', 1, null),
(3, 'LOGITECH', 'black', 2, true, 'K-3', 52.5, timestamp '2026-01-01 10:00:00', 0, null),
(4, 'LOGITECH', 'white', 2, true, 'K-4', 53.5, timestamp '2026-01-01 10:00:00', 0, null),
(5, 'HP', 'black', 1, false, 'K-5', 54.5, timestamp '2026-01-01 10:00:00', 1, null),
(6, 'HP', 'white', 1, false, 'K-6', 55.5, timestamp '2026-01-01 10:00:00', 1, null),
(7, 'DELL', 'black', 2, true, 'K-7', 56.5, timestamp '2026-01-01 10:00:00', 0, null),
(8, 'DELL', 'white', 2, true, 'K-8', 57.5, timestamp '2026-01-01 10:00:00', 0, null),
(9, 'LOGITECH', 'black', 1, false, 'K-9', 58.5, timestamp '2026-01-01 10:00:00', 1, null),
(10, 'LOGITECH', 'white', 1, false, 'K-10', 59.5, timestamp '2026-01-01 10:00:00', 1, null);

insert into t_mouse (id, brand, color, is_wireless, model, price, production_date, type, photo) values
(1, 'AUSU', 'black', false, 'MS-1', 30.5, timestamp '2026-01-01 10:00:00', 1, null),
(2, 'AUSU', 'white', false, 'MS-2', 31.5, timestamp '2026-01-01 10:00:00', 1, null),
(3, 'LOGITECH', 'black', true, 'MS-3', 32.5, timestamp '2026-01-01 10:00:00', 0, null),
(4, 'LOGITECH', 'white', true, 'MS-4', 33.5, timestamp '2026-01-01 10:00:00', 0, null),
(5, 'HP', 'black', false, 'MS-5', 34.5, timestamp '2026-01-01 10:00:00', 1, null),
(6, 'HP', 'white', false, 'MS-6', 35.5, timestamp '2026-01-01 10:00:00', 1, null),
(7, 'AUSU', 'black', true, 'MS-7', 36.5, timestamp '2026-01-01 10:00:00', 0, null),
(8, 'AUSU', 'white', true, 'MS-8', 37.5, timestamp '2026-01-01 10:00:00', 0, null),
(9, 'LOGITECH', 'black', false, 'MS-9', 38.5, timestamp '2026-01-01 10:00:00', 1, null),
(10, 'LOGITECH', 'white', false, 'MS-10', 39.5, timestamp '2026-01-01 10:00:00', 1, null);

insert into t_software (id, name, file_size, vender, version) values
(1, 'Office-1', 1001, 'Microsoft', '1.0'),
(2, 'Office-2', 1002, 'Microsoft', '1.0'),
(3, 'Office-3', 1003, 'Microsoft', '1.0'),
(4, 'Office-4', 1004, 'Microsoft', '1.0'),
(5, 'Office-5', 1005, 'Microsoft', '1.0'),
(6, 'Office-6', 1006, 'Microsoft', '1.0'),
(7, 'Office-7', 1007, 'Microsoft', '1.0'),
(8, 'Office-8', 1008, 'Microsoft', '1.0'),
(9, 'Office-9', 1009, 'Microsoft', '1.0'),
(10, 'Office-10', 1010, 'Microsoft', '1.0');

insert into t_computer (id, brand, model, price, mainframe_id, monitor_id, mouse_id, keyboard_id, production_date, photo) values
(1, 'HP', 'C-1', 1000.5, 1, 1, 1, 1, timestamp '2026-01-01 10:00:00', null),
(2, 'HP', 'C-2', 1001.5, 2, 2, 2, 2, timestamp '2026-01-01 10:00:00', null),
(3, 'DELL', 'C-3', 1002.5, 3, 3, 3, 3, timestamp '2026-01-01 10:00:00', null),
(4, 'DELL', 'C-4', 1003.5, 4, 4, 4, 4, timestamp '2026-01-01 10:00:00', null),
(5, 'LENOVO', 'C-5', 1004.5, 5, 5, 5, 5, timestamp '2026-01-01 10:00:00', null),
(6, 'LENOVO', 'C-6', 1005.5, 6, 6, 6, 6, timestamp '2026-01-01 10:00:00', null),
(7, 'HP', 'C-7', 1006.5, 7, 7, 7, 7, timestamp '2026-01-01 10:00:00', null),
(8, 'HP', 'C-8', 1007.5, 8, 8, 8, 8, timestamp '2026-01-01 10:00:00', null),
(9, 'DELL', 'C-9', 1008.5, 9, 9, 9, 9, timestamp '2026-01-01 10:00:00', null),
(10, 'DELL', 'C-10', 1009.5, 10, 10, 10, 10, timestamp '2026-01-01 10:00:00', null);

insert into t_computer_user (pk_id, foreign_key, user, idx) values
(1, 1, 'user-1', 1),
(2, 2, 'user-2', 1),
(3, 3, 'user-3', 1),
(4, 4, 'user-4', 1),
(5, 5, 'user-5', 1),
(6, 6, 'user-6', 1),
(7, 7, 'user-7', 1),
(8, 8, 'user-8', 1),
(9, 9, 'user-9', 1),
(10, 10, 'user-10', 1);

insert into t_computer_software (computer_id, software_id) values
(1, 1), (1, 2), (1, 3),
(2, 1), (2, 2), (2, 3),
(3, 1), (3, 2), (3, 3),
(4, 1), (4, 2), (4, 3),
(5, 1), (5, 2), (5, 3),
(6, 1), (6, 2), (6, 3),
(7, 1), (7, 2), (7, 3),
(8, 1), (8, 2), (8, 3),
(9, 1), (9, 2), (9, 3),
(10, 1), (10, 2), (10, 3);

CREATE TABLE simulation_settings (
    id smallint PRIMARY KEY CHECK (id = 1),
    currency varchar(3) NOT NULL CHECK (currency = 'MYR')
);

INSERT INTO simulation_settings (id, currency) VALUES (1, 'MYR');

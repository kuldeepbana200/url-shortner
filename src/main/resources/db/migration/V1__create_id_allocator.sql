CREATE TABLE id_allocator
(
    allocator_name VARCHAR(50) PRIMARY KEY,

    next_id        BIGINT NOT NULL
        CHECK (next_id >= 1)
);

INSERT INTO id_allocator (allocator_name,
                          next_id)
VALUES ('url', 1);

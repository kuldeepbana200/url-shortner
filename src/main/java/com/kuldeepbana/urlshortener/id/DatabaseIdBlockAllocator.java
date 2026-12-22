package com.kuldeepbana.urlshortener.id;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// Gives a new ID block each time allocateBlock() is called. The implementation uses a database to ensure uniqueness.
@Repository
public class DatabaseIdBlockAllocator implements IdBlockAllocator {

    private final JdbcTemplate jdbcTemplate;
    private final int blockSize;

    public DatabaseIdBlockAllocator(
        JdbcTemplate jdbcTemplate,
        @Value("${app.id-generator.block-size:10000}")
        int blockSize
    ) {
        if (blockSize <= 0 || blockSize > IdBlock.MAX_ID) {
            throw new IllegalArgumentException(
                "Invalid block size"
            );
        }

        this.jdbcTemplate = jdbcTemplate;
        this.blockSize = blockSize;
    }

    @Override
    @Transactional
    public IdBlock allocateBlock() {

        String sql = """
            UPDATE id_allocator
            SET next_id = next_id + ?
            WHERE allocator_name = 'url'
              AND next_id <= ?
            RETURNING next_id - ? AS start_id,
                      next_id - 1 AS end_id
            """;

        long maximumStart =
            IdBlock.MAX_ID - blockSize + 1L;

        List<IdBlock> blocks = jdbcTemplate.query(
            sql,
            (rs, rowNum) -> new IdBlock(
                rs.getLong("start_id"),
                rs.getLong("end_id")
            ),
            blockSize,
            maximumStart,
            blockSize
        );

        if (blocks.isEmpty()) {
            throw new IllegalStateException(
                "ID capacity exhausted or allocator row missing"
            );
        }

        return blocks.get(0);
    }
}

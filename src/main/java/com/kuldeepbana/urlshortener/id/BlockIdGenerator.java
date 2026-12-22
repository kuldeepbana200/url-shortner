package com.kuldeepbana.urlshortener.id;

// Its responsibility is to generate individual IDs from a reserved block.
public class BlockIdGenerator implements IdGenerator {

    private final IdBlockAllocator blockAllocator;
    private final int blockSize;

    private IdBlock currentBlock;
    private long nextId;

    public BlockIdGenerator(
        IdBlockAllocator blockAllocator,
        int blockSize
    ) {
        if (blockSize <= 0) {
            throw new IllegalArgumentException(
                "Block size must be positive"
            );
        }

        this.blockAllocator = blockAllocator;
        this.blockSize = blockSize;
    }

//    synchronized ensures that only one thread at a time can execute this method on the same generator object.
    @Override
    public synchronized long nextId() {

        if (currentBlock == null ||
            nextId > currentBlock.endInclusive()) {

            currentBlock = blockAllocator.allocateBlock();

            if (currentBlock == null ||
                currentBlock.size() > blockSize) {
                throw new IllegalStateException(
                    "Invalid ID block received"
                );
            }

            nextId = currentBlock.startInclusive();
        }

        return nextId++;
    }
}

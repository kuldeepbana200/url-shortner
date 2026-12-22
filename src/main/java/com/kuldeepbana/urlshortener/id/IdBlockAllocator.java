package com.kuldeepbana.urlshortener.id;

// Gives a new ID block each time allocateBlock() is called. The implementation may use a database, a distributed ID generator, or any other mechanism to ensure uniqueness.
public interface IdBlockAllocator {

    IdBlock allocateBlock();
}

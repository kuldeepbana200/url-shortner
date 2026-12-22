package com.kuldeepbana.urlshortener.id;

// Gives a new ID each time nextId() is called. The implementation may use a database, a distributed ID generator, or any other mechanism to ensure uniqueness.
public interface IdGenerator {

    long nextId();
}

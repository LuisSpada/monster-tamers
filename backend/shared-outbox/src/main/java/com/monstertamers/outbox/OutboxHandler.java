package com.monstertamers.outbox;

public interface OutboxHandler<T> {

    String type();

    Class<T> payloadType();

    void handle(T payload);
}

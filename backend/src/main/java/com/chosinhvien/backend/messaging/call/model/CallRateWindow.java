package com.chosinhvien.backend.messaging.call.model;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class CallRateWindow {

    private long startedAtNanos;
    private int count;

    public CallRateWindow(long startedAtNanos) {
        this.startedAtNanos = startedAtNanos;
    }
}

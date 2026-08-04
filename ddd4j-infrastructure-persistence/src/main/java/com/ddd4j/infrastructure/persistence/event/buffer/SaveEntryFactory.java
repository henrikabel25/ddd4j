package com.ddd4j.infrastructure.persistence.event.buffer;

import com.lmax.disruptor.EventFactory;

public class SaveEntryFactory implements EventFactory<SaveEntry> {

    @Override
    public SaveEntry newInstance() {
        return new SaveEntry();
    }
}

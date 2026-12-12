package ru.itmo.ddia.hw4.mapreduce;

import org.apache.hadoop.io.Writable;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.math.BigDecimal;

public final class EventStatsWritable implements Writable {
    private long count;
    private long amountMinor;

    public EventStatsWritable() {
        this(0, 0);
    }

    public EventStatsWritable(long count, long amountMinor) {
        set(count, amountMinor);
    }

    public EventStatsWritable set(long count, long amountMinor) {
        this.count = count;
        this.amountMinor = amountMinor;
        return this;
    }

    public long getCount() {
        return count;
    }

    public long getAmountMinor() {
        return amountMinor;
    }

    public void add(EventStatsWritable other) {
        count = Math.addExact(count, other.count);
        amountMinor = Math.addExact(amountMinor, other.amountMinor);
    }

    public static EventStatsWritable sum(Iterable<EventStatsWritable> values) {
        EventStatsWritable total = new EventStatsWritable();
        for (EventStatsWritable value : values) {
            total.add(value);
        }
        return total;
    }

    @Override
    public void write(DataOutput output) throws IOException {
        output.writeLong(count);
        output.writeLong(amountMinor);
    }

    @Override
    public void readFields(DataInput input) throws IOException {
        count = input.readLong();
        amountMinor = input.readLong();
    }

    @Override
    public String toString() {
        return count + "\t" + BigDecimal.valueOf(amountMinor, 2).toPlainString();
    }
}
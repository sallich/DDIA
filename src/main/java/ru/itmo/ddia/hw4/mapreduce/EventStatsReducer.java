package ru.itmo.ddia.hw4.mapreduce;

import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Reducer;

import java.io.IOException;

public final class EventStatsReducer extends Reducer<Text, EventStatsWritable, Text, EventStatsWritable> {
    @Override
    protected void reduce(Text type, Iterable<EventStatsWritable> values, Context context)
            throws IOException, InterruptedException {
        context.write(type, EventStatsWritable.sum(values));
    }
}
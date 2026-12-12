package ru.itmo.ddia.hw4.mapreduce;

import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Mapper;

import java.io.IOException;
import java.util.Optional;

public final class EventStatsMapper extends Mapper<LongWritable, Text, Text, EventStatsWritable> {
    private final Text outputKey = new Text();
    private final EventStatsWritable outputValue = new EventStatsWritable();

    @Override
    protected void map(LongWritable offset, Text line, Context context) throws IOException, InterruptedException {
        Optional<EventCsvParser.ParsedEvent> parsed = EventCsvParser.parse(line.toString());
        if (!parsed.isPresent()) {
            context.getCounter(EventCounters.BROKEN_RECORDS).increment(1);
            return;
        }

        EventCsvParser.ParsedEvent event = parsed.get();
        outputKey.set(event.type());
        outputValue.set(1, event.amountMinor());
        context.write(outputKey, outputValue);
    }
}
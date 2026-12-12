package ru.itmo.ddia.hw4.mapreduce;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.conf.Configured;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.TaskCounter;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.input.TextInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.util.Tool;
import org.apache.hadoop.util.ToolRunner;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class EventStatsJob extends Configured implements Tool {
    public static void main(String[] args) throws Exception {
        int exitCode = ToolRunner.run(new Configuration(), new EventStatsJob(), args);
        System.exit(exitCode);
    }

    @Override
    public int run(String[] args) throws Exception {
        boolean useCombiner = true;
        List<String> paths = new ArrayList<>();
        for (String argument : args) {
            if ("--no-combiner".equals(argument)) {
                useCombiner = false;
            } else {
                paths.add(argument);
            }
        }

        if (paths.size() != 2) {
            System.err.println("Usage: <input> <output> [--no-combiner]");
            return 2;
        }

        Job job = createJob(getConf(), paths.get(0), paths.get(1), useCombiner);
        boolean succeeded = job.waitForCompletion(true);
        printCounters(job);
        return succeeded ? 0 : 1;
    }

    static Job createJob(Configuration configuration, String input, String output, boolean useCombiner)
            throws IOException {
        String suffix = useCombiner ? "with-combiner" : "no-combiner";
        Job job = Job.getInstance(configuration, "event-stats-" + suffix);
        job.setJarByClass(EventStatsJob.class);
        job.setMapperClass(EventStatsMapper.class);
        job.setReducerClass(EventStatsReducer.class);
        if (useCombiner) {
            job.setCombinerClass(EventStatsReducer.class);
        }

        job.setInputFormatClass(TextInputFormat.class);
        job.setMapOutputKeyClass(Text.class);
        job.setMapOutputValueClass(EventStatsWritable.class);
        job.setOutputKeyClass(Text.class);
        job.setOutputValueClass(EventStatsWritable.class);
        job.setNumReduceTasks(1);

        FileInputFormat.addInputPath(job, new Path(input));
        FileOutputFormat.setOutputPath(job, new Path(output));
        return job;
    }

    private static void printCounters(Job job) throws IOException {
        System.out.printf("BROKEN_RECORDS=%d%n",
                job.getCounters().findCounter(EventCounters.BROKEN_RECORDS).getValue());
        System.out.printf("MAP_OUTPUT_RECORDS=%d%n",
                job.getCounters().findCounter(TaskCounter.MAP_OUTPUT_RECORDS).getValue());
        System.out.printf("REDUCE_INPUT_RECORDS=%d%n",
                job.getCounters().findCounter(TaskCounter.REDUCE_INPUT_RECORDS).getValue());
    }
}
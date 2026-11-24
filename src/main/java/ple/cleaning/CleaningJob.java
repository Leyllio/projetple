package ple.cleaning;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.conf.Configured;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.IntWritable;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.NullWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.util.Tool;
import org.apache.hadoop.util.ToolRunner;

import java.io.IOException;

import ple.common.Config;
import ple.common.GameRecord;
import ple.common.JsonGameParser;

public final class CleaningJob extends Configured implements Tool {
    public CleaningJob() {
    }

    public CleaningJob(Configuration conf) {
        super(conf);
    }

    public enum Counters {
        RAW_LINES,
        INVALID_RECORD,
        EXACT_DUPLICATES,
        GAME_DUPLICATES,
        CLEAN_RECORDS
    }

    public static final class NormalizeMapper extends Mapper<LongWritable, Text, Text, IntWritable> {
        private JsonGameParser parser;

        @Override
        protected void setup(Context context) {
            Configuration conf = context.getConfiguration();
            parser = new JsonGameParser(
                    Config.getLong(conf, Config.TIME_WINDOW_MS, 5000L),
                    Config.getLong(conf, Config.TIME_TOLERANCE_MS, 3000L),
                    Config.getInt(conf, Config.DECK_SIZE, 8));
        }

        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            context.getCounter(Counters.RAW_LINES).increment(1L);
            GameRecord record = parser.parse(value.toString());
            if (record == null) {
                context.getCounter(Counters.INVALID_RECORD).increment(1L);
                return;
            }
            context.write(new Text(record.toLine()), new IntWritable(1));
        }
    }

    public static final class LineSumCombiner extends Reducer<Text, IntWritable, Text, IntWritable> {
        @Override
        protected void reduce(Text key, Iterable<IntWritable> values, Context context)
                throws IOException, InterruptedException {
            int total = 0;
            for (IntWritable value : values) {
                total += value.get();
            }
            context.write(key, new IntWritable(total));
        }
    }

    public static final class LineIdentityMapper extends Mapper<LongWritable, Text, Text, IntWritable> {
        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            context.write(value, new IntWritable(1));
        }
    }

    public static final class UniqueLineReducer extends Reducer<Text, IntWritable, Text, NullWritable> {
        @Override
        protected void reduce(Text key, Iterable<IntWritable> values, Context context)
                throws IOException, InterruptedException {
            int total = 0;
            for (IntWritable value : values) {
                total += value.get();
            }
            if (total > 1) {
                context.getCounter(Counters.EXACT_DUPLICATES).increment(total - 1L);
            }
            context.write(key, NullWritable.get());
        }
    }

    public static final class GameKeyMapper extends Mapper<LongWritable, Text, Text, Text> {
        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            GameRecord record = GameRecord.fromLine(value.toString());
            if (record == null) {
                context.getCounter(Counters.INVALID_RECORD).increment(1L);
                return;
            }
            GameRecord canonical = record.canonicalOrder();
            Text line = new Text(canonical.toLine());
            context.write(gameKey(canonical, canonical.bucketOne()), line);
            if (canonical.bucketTwo() != canonical.bucketOne()) {
                context.write(gameKey(canonical, canonical.bucketTwo()), line);
            }
        }

        private Text gameKey(GameRecord record, long bucket) {
            return new Text(record.playerA() + "\t" + record.playerB() + "\t" + record.round() + "\t" + bucket);
        }
    }

    public static final class SingleGameKeyMapper extends Mapper<LongWritable, Text, Text, Text> {
        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            GameRecord record = GameRecord.fromLine(value.toString());
            if (record == null) {
                context.getCounter(Counters.INVALID_RECORD).increment(1L);
                return;
            }
            GameRecord canonical = record.canonicalOrder();
            context.write(gameKey(canonical, canonical.bucketOne()), new Text(canonical.toLine()));
        }

        private Text gameKey(GameRecord record, long bucket) {
            return new Text(record.playerA() + "\t" + record.playerB() + "\t" + record.round() + "\t" + bucket);
        }
    }

    public static final class UniqueGameReducer extends Reducer<Text, Text, Text, NullWritable> {
        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            Text kept = null;
            int total = 0;
            for (Text value : values) {
                if (kept == null) {
                    kept = new Text(value);
                }
                total++;
            }
            if (total > 1) {
                context.getCounter(Counters.GAME_DUPLICATES).increment(total - 1L);
            }
            if (kept != null) {
                context.write(kept, NullWritable.get());
                context.getCounter(Counters.CLEAN_RECORDS).increment(1L);
            }
        }
    }

    @Override
    public int run(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("Usage: clean <input> <temporaryLines> <temporaryGames> <output>");
            return 2;
        }
        Configuration conf = getConf();
        Job normalize = Job.getInstance(conf, "ple-clean-normalize");
        normalize.setJarByClass(CleaningJob.class);
        normalize.setMapperClass(NormalizeMapper.class);
        normalize.setCombinerClass(LineSumCombiner.class);
        normalize.setReducerClass(UniqueLineReducer.class);
        normalize.setOutputKeyClass(Text.class);
        normalize.setOutputValueClass(IntWritable.class);
        normalize.setMapOutputValueClass(IntWritable.class);
        FileInputFormat.addInputPath(normalize, new Path(args[0]));
        FileOutputFormat.setOutputPath(normalize, new Path(args[1]));
        if (!normalize.waitForCompletion(true)) {
            return 1;
        }

        Job deduplicate = Job.getInstance(conf, "ple-clean-dedup-games");
        deduplicate.setJarByClass(CleaningJob.class);
        deduplicate.setMapperClass(GameKeyMapper.class);
        deduplicate.setReducerClass(UniqueGameReducer.class);
        deduplicate.setOutputKeyClass(Text.class);
        deduplicate.setOutputValueClass(NullWritable.class);
        deduplicate.setMapOutputKeyClass(Text.class);
        deduplicate.setMapOutputValueClass(Text.class);
        FileInputFormat.addInputPath(deduplicate, new Path(args[1]));
        FileOutputFormat.setOutputPath(deduplicate, new Path(args[2]));
        if (!deduplicate.waitForCompletion(true)) {
            return 1;
        }

        Job finalDedup = Job.getInstance(conf, "ple-clean-final-dedup");
        finalDedup.setJarByClass(CleaningJob.class);
        finalDedup.setMapperClass(SingleGameKeyMapper.class);
        finalDedup.setReducerClass(UniqueGameReducer.class);
        finalDedup.setOutputKeyClass(Text.class);
        finalDedup.setOutputValueClass(NullWritable.class);
        finalDedup.setMapOutputKeyClass(Text.class);
        finalDedup.setMapOutputValueClass(Text.class);
        FileInputFormat.addInputPath(finalDedup, new Path(args[2]));
        FileOutputFormat.setOutputPath(finalDedup, new Path(args[3]));
        return finalDedup.waitForCompletion(true) ? 0 : 1;
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new CleaningJob(), args));
    }
}

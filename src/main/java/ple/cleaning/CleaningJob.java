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
import ple.common.JobUtil;
import ple.common.JsonGameParser;

/**
 * Partie I : nettoyage du master dataset.
 *
 * <p>Trois jobs MapReduce sont enchaînés : normalisation/déduplication exacte des lignes,
 * déduplication des parties miroirs (A vs B et B vs A) puis déduplication finale pour les
 * enregistrements à cheval sur deux buckets temporels. La clé miroir utilise la paire de
 * decks canonique, le round et le bucket temporel, jamais les tags joueurs.</p>
 */
public final class CleaningJob extends Configured implements Tool {
    private static final String KEY_SEPARATOR = "\t";
    private static final String JSON_OUTPUT_KEY = "ple.clean.output.json";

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
            parser = new JsonGameParser(Config.timeWindow(conf), Config.timeTolerance(conf), Config.deckSize(conf));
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
            context.write(key, new IntWritable(sumInts(values)));
        }
    }

    public static final class UniqueLineReducer extends Reducer<Text, IntWritable, Text, NullWritable> {
        @Override
        protected void reduce(Text key, Iterable<IntWritable> values, Context context)
                throws IOException, InterruptedException {
            int total = sumInts(values);
            if (total > 1) {
                context.getCounter(Counters.EXACT_DUPLICATES).increment(total - 1L);
            }
            context.write(key, NullWritable.get());
        }
    }

    /**
     * Construit la clé de déduplication d'une partie. Les deux decks sont triés pour que
     * les enregistrements miroirs produisent exactement la même clé.
     *
     * @param record partie normalisée
     * @param bucket bucket temporel (date / fenêtre)
     * @return clé textuelle stable
     */
    static String gameKey(GameRecord record, long bucket) {
        String firstDeck = record.deckA();
        String secondDeck = record.deckB();
        if (firstDeck.compareTo(secondDeck) > 0) {
            String swap = firstDeck;
            firstDeck = secondDeck;
            secondDeck = swap;
        }
        return firstDeck + KEY_SEPARATOR + secondDeck + KEY_SEPARATOR
                + record.round() + KEY_SEPARATOR + bucket;
    }

    private abstract static class GameKeyMapperBase extends Mapper<LongWritable, Text, Text, Text> {
        protected GameRecord canonicalRecord(Text value, Context context) {
            GameRecord record = GameRecord.fromLine(value.toString());
            if (record == null) {
                context.getCounter(Counters.INVALID_RECORD).increment(1L);
                return null;
            }
            return record.canonicalOrder();
        }

        protected Text gameKey(GameRecord record, long bucket) {
            return new Text(CleaningJob.gameKey(record, bucket));
        }
    }

    public static final class GameKeyMapper extends GameKeyMapperBase {
        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            GameRecord canonical = canonicalRecord(value, context);
            if (canonical == null) {
                return;
            }
            Text line = new Text(canonical.toLine());
            context.write(gameKey(canonical, canonical.bucketOne()), line);
            if (canonical.bucketTwo() != canonical.bucketOne()) {
                context.write(gameKey(canonical, canonical.bucketTwo()), line);
            }
        }
    }

    public static final class SingleGameKeyMapper extends GameKeyMapperBase {
        @Override
        protected void map(LongWritable key, Text value, Context context) throws IOException, InterruptedException {
            GameRecord canonical = canonicalRecord(value, context);
            if (canonical == null) {
                return;
            }
            context.write(gameKey(canonical, canonical.bucketOne()), new Text(canonical.toLine()));
        }
    }

    public static final class UniqueGameReducer extends Reducer<Text, Text, Text, NullWritable> {
        private boolean jsonOutput;

        @Override
        protected void setup(Context context) {
            jsonOutput = context.getConfiguration().getBoolean(JSON_OUTPUT_KEY, false);
        }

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
                String output = kept.toString();
                if (jsonOutput) {
                    GameRecord record = GameRecord.fromLine(output);
                    if (record == null) {
                        throw new IOException("Unable to serialize invalid cleaned game record");
                    }
                    output = record.toJsonLine();
                }
                context.write(new Text(output), NullWritable.get());
                context.getCounter(Counters.CLEAN_RECORDS).increment(1L);
            }
        }
    }

    private static int sumInts(Iterable<IntWritable> values) {
        int total = 0;
        for (IntWritable value : values) {
            total += value.get();
        }
        return total;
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
        JobUtil.configureReducers(normalize, conf, new Path(args[0]));
        JobUtil.configureIntermediateCompression(normalize, conf);
        JobUtil.configureMapOutputCompression(normalize, conf);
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
        JobUtil.configureReducers(deduplicate, conf, new Path(args[1]));
        JobUtil.configureIntermediateCompression(deduplicate, conf);
        JobUtil.configureMapOutputCompression(deduplicate, conf);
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
        finalDedup.getConfiguration().setBoolean(JSON_OUTPUT_KEY, true);
        FileInputFormat.addInputPath(finalDedup, new Path(args[2]));
        FileOutputFormat.setOutputPath(finalDedup, new Path(args[3]));
        JobUtil.configureReducers(finalDedup, conf, new Path(args[2]));
        JobUtil.configureMapOutputCompression(finalDedup, conf);
        return finalDedup.waitForCompletion(true) ? 0 : 1;
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new CleaningJob(), args));
    }
}

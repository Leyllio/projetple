package ple.common;

import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileStatus;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.compress.GzipCodec;
import org.apache.hadoop.io.compress.SnappyCodec;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;

import java.io.IOException;

public final class JobUtil {
    private static final long DEFAULT_REDUCER_BYTES = 128L * 1024L * 1024L;
    private static final int DEFAULT_MAX_REDUCERS = 280;
    private static final String MAP_OUTPUT_COMPRESS = "mapreduce.map.output.compress";
    private static final String MAP_OUTPUT_CODEC = "mapreduce.map.output.compress.codec";

    private JobUtil() {
    }

    public static long inputSize(Configuration conf, Path input) throws IOException {
        FileSystem fs = input.getFileSystem(conf);
        FileStatus[] statuses = fs.globStatus(input);
        if (statuses == null) {
            return 0L;
        }
        long total = 0L;
        for (FileStatus status : statuses) {
            if (status.isDirectory()) {
                total += fs.getContentSummary(status.getPath()).getLength();
            } else {
                total += status.getLen();
            }
        }
        return total;
    }

    public static int reducers(Configuration conf, long inputBytes) {
        int fixed = conf.getInt(Config.REDUCERS, 0);
        if (fixed > 0) {
            return fixed;
        }
        long target = conf.getLong(Config.REDUCER_BYTES, DEFAULT_REDUCER_BYTES);
        if (target <= 0L) {
            target = DEFAULT_REDUCER_BYTES;
        }
        long computed = (inputBytes + target - 1L) / target;
        int max = conf.getInt(Config.MAX_REDUCERS, DEFAULT_MAX_REDUCERS);
        if (max < 1) {
            max = DEFAULT_MAX_REDUCERS;
        }
        return (int) Math.max(1L, Math.min((long) max, computed));
    }

    public static int configureReducers(Job job, Configuration conf, Path input) throws IOException {
        int reducers = reducers(conf, inputSize(conf, input));
        job.setNumReduceTasks(reducers);
        return reducers;
    }

    public static void configureIntermediateCompression(Job job, Configuration conf) {
        if (!conf.getBoolean(Config.COMPRESS_INTERMEDIATE, false)) {
            return;
        }
        FileOutputFormat.setCompressOutput(job, true);
        FileOutputFormat.setOutputCompressorClass(job, GzipCodec.class);
    }

    public static void configureMapOutputCompression(Job job, Configuration conf) {
        if (!conf.getBoolean(Config.COMPRESS_MAP_OUTPUT, true)) {
            return;
        }
        Configuration jobConf = job.getConfiguration();
        jobConf.setBoolean(MAP_OUTPUT_COMPRESS, true);
        if (jobConf.get(MAP_OUTPUT_CODEC) == null) {
            jobConf.set(MAP_OUTPUT_CODEC, SnappyCodec.class.getName());
        }
    }
}

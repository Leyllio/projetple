package ple;

import org.apache.hadoop.conf.Configured;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.util.Tool;
import org.apache.hadoop.util.ToolRunner;

import java.util.Arrays;

import ple.cleaning.CleaningJob;
import ple.graph.GraphJob;
import ple.stats.AggregateStatsJob;
import ple.stats.StatsJob;

/**
 * Point d'entrée CLI : {@code clean}, {@code graph}, {@code stats}, {@code stats-agg}
 * ou {@code all}.
 */
public final class Main extends Configured implements Tool {
    private static final String CMD_CLEAN = "clean";
    private static final String CMD_GRAPH = "graph";
    private static final String CMD_STATS = "stats";
    private static final String CMD_STATS_AGG = "stats-agg";
    private static final String CMD_ALL = "all";

    private static final String DIR_TMP_CLEAN = "tmp-clean";
    private static final String DIR_TMP_GAMES = "tmp-games";
    private static final String DIR_CLEAN = "clean";
    private static final String DIR_NODES = "nodes";
    private static final String DIR_EDGES = "edges";
    private static final String DIR_STATS = "stats";
    private static final String DIR_CACHE = "cache";
    private static final String FILE_NODES_CACHE = "nodes.tsv";

    private static final int USAGE_ERROR = 2;
    private static final int ALL_ARG_COUNT = 2;

    @Override
    public int run(String[] args) throws Exception {
        if (args.length == 0) {
            usage();
            return USAGE_ERROR;
        }
        String command = args[0];
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (command) {
            case CMD_CLEAN:
                return ToolRunner.run(new CleaningJob(getConf()), rest);
            case CMD_GRAPH:
                return ToolRunner.run(new GraphJob(getConf()), rest);
            case CMD_STATS:
                return ToolRunner.run(new StatsJob(getConf()), rest);
            case CMD_STATS_AGG:
                return ToolRunner.run(new AggregateStatsJob(getConf()), rest);
            case CMD_ALL:
                return runAll(rest);
            default:
                usage();
                return USAGE_ERROR;
        }
    }

    private int runAll(String[] args) throws Exception {
        if (args.length != ALL_ARG_COUNT) {
            System.err.println("Usage: all <rawInput> <baseOutput>");
            return USAGE_ERROR;
        }
        Path base = new Path(args[1]);
        String cleanTmp = new Path(base, DIR_TMP_CLEAN).toString();
        String gamesTmp = new Path(base, DIR_TMP_GAMES).toString();
        String clean = new Path(base, DIR_CLEAN).toString();
        String nodes = new Path(base, DIR_NODES).toString();
        String edges = new Path(base, DIR_EDGES).toString();
        String stats = new Path(base, DIR_STATS).toString();
        String cache = new Path(new Path(base, DIR_CACHE), FILE_NODES_CACHE).toString();
        int code = ToolRunner.run(new CleaningJob(getConf()),
                new String[]{args[0], cleanTmp, gamesTmp, clean});
        if (code != 0) {
            return code;
        }
        code = ToolRunner.run(new GraphJob(getConf()), new String[]{clean, nodes, edges});
        if (code != 0) {
            return code;
        }
        return ToolRunner.run(new StatsJob(getConf()), new String[]{nodes, edges, stats, cache});
    }

    private void usage() {
        System.err.println("Usage: ple.Main <clean|graph|stats|stats-agg|all> ...");
        System.err.println("  clean <rawInput> <temporaryLines> <temporaryGames> <output>");
        System.err.println("  graph <cleanInput> <nodesOutput> <edgesOutput>");
        System.err.println("  stats <nodesDir> <edgesDir> <output> <cacheFile>");
        System.err.println("  stats-agg <nodesDir> <edgesDir> <output> <cacheFile>");
        System.err.println("  all <rawInput> <baseOutput>");
    }

    public static void main(String[] args) throws Exception {
        System.exit(ToolRunner.run(new Main(), args));
    }
}

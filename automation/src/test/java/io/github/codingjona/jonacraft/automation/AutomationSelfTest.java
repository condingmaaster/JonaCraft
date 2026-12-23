package io.github.codingjona.jonacraft.automation;

import io.github.codingjona.jonacraft.automation.logic.Script;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Dependency-free checks of the script language: parsing, running, limits and robustness (no Minecraft). */
public final class AutomationSelfTest {
    private static int checks;

    /** Test host: signals per side, container contents, recorded outputs and moves. */
    private static final class TestHost implements Script.Host {
        final Map<String, Integer> inputs = new HashMap<>();
        final Map<String, Integer> outputs = new HashMap<>();
        final Map<String, Integer> counts = new HashMap<>();
        final List<String> moves = new ArrayList<>();
        long time = 6000;
        boolean rain;

        @Override public int input(String direction) { return inputs.getOrDefault(direction, 0); }
        @Override public void output(String direction, int level) { outputs.put(direction, level); }
        @Override public int count(String direction, String item) { return counts.getOrDefault(direction + ":" + item, 0); }
        @Override public int move(String from, String to, String item, int amount) {
            moves.add(from + ">" + to + " " + item + " " + amount);
            return amount;
        }
        @Override public long dayTime() { return time; }
        @Override public boolean raining() { return rain; }
    }

    public static void main(String[] args) throws Exception {
        language();
        limits();
        errors();
        robustness();
        resources();
        System.out.println("AutomationSelfTest passed: " + checks + " checks");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("check " + checks + " failed");
        checks++;
    }

    private static Script.Result run(String source, TestHost host, Map<String, Long> memory) throws Script.ScriptException {
        return Script.compile(source).run(host, memory);
    }

    private static long value(String expression) throws Exception {
        Map<String, Long> memory = new HashMap<>();
        Script.Result result = run("$r = " + expression, new TestHost(), memory);
        check(result.error() == null);
        return memory.get("$r");
    }

    private static void language() throws Exception {
        check(value("1 + 2 * 3") == 7 && value("(1 + 2) * 3") == 9 && value("10 - 4 - 3") == 3 && value("7 / 2") == 3 && value("7 % 4") == 3);
        check(value("-3 + 5") == 2 && value("not 0") == 1 && value("not 5") == 0 && value("2 < 3") == 1 && value("3 <= 2") == 0);
        check(value("1 and 0") == 0 && value("0 or 4") == 1 && value("1 == 1 and 2 != 3") == 1 && value("true") == 1 && value("false") == 0);
        check(value("abs(0 - 5)") == 5 && value("min(3, 9)") == 3 && value("max(3, 9)") == 9);
        check(value("999999 * 999999") == Script.LIMIT && value("0 - 999999 * 999999") == -Script.LIMIT);   // saturates
        TestHost host = new TestHost();
        host.inputs.put("north", 7);
        host.counts.put("down:minecraft:wheat", 40);
        host.time = 30000;
        host.rain = true;
        Map<String, Long> memory = new HashMap<>();
        Script.Result result = run("""
                # a controller that feeds when the hopper below is low
                let wheat = count("down", "wheat")
                if in("north") > 5 and wheat < 64 then
                    move("down", "east", "minecraft:wheat", 8)
                    out("up", in("north") * 2)
                else
                    out("up", 0)
                end
                $ticks = $ticks + 1
                log("wheat", wheat, "time", time(), rain())
                """, host, memory);
        check(result.error() == null && host.moves.equals(List.of("down>east minecraft:wheat 8")));
        check(host.outputs.get("up") == 14 && memory.get("$ticks") == 1);
        check(result.log().equals(List.of("wheat 40 time 6000 1")));
        run("$ticks = $ticks + 1", host, memory);
        check(memory.get("$ticks") == 2);
        // Output is clamped to the redstone range.
        run("out(\"west\", 99)\nout(\"east\", 0 - 4)", host, memory);
        check(host.outputs.get("west") == 15 && host.outputs.get("east") == 0);
        // Loops count down and end.
        Map<String, Long> loop = new HashMap<>();
        check(run("let i = 0\nwhile i < 10 do i = i + 1 end\n$i = i", new TestHost(), loop).error() == null && loop.get("$i") == 10);
        // Nested blocks, else-less if.
        Map<String, Long> nested = new HashMap<>();
        check(run("let a = 3\nif a > 1 then if a > 2 then $x = 1 end end\nif a > 5 then $y = 1 else $y = 2 end", new TestHost(), nested).error() == null
                && nested.get("$x") == 1 && nested.get("$y") == 2);
        check(run("$n = $n + 1\nout(\"north\", 7)", new TestHost(), new HashMap<>()).error() == null);
        // Unset names read as 0, comments and blank lines are ignored.
        check(value("unknown + 1") == 1);
    }

    private static void limits() throws Exception {
        Script.Result endless = run("while 1 do end", new TestHost(), new HashMap<>());
        check(endless.error() != null && endless.error().contains("budget") && endless.steps() == Script.MAX_STEPS);
        Script.Result heavy = run("let i = 0\nwhile i < 100000 do i = i + 1 end", new TestHost(), new HashMap<>());
        check(heavy.error() != null && heavy.error().contains("budget"));
        // A script of many cheap statements still stops at the budget.
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 190; i++) many.append("let a = 1 + 2 + 3\n");
        check(run(many.toString(), new TestHost(), new HashMap<>()).error() != null);
        // Persistent variables: at most 16.
        StringBuilder vars = new StringBuilder();
        for (int i = 0; i < 17; i++) vars.append("$v").append(i).append(" = 1\n");
        Map<String, Long> memory = new HashMap<>();
        Script.Result tooMany = run(vars.toString(), new TestHost(), memory);
        check(tooMany.error() != null && memory.size() == Script.MAX_PERSISTENT);
        // Log: at most 4 lines of 80 characters.
        Script.Result logs = run("log(\"a\")\nlog(\"b\")\nlog(\"c\")\nlog(\"d\")\nlog(\"e\")\nlog(\"" + "x".repeat(200) + "\")", new TestHost(), new HashMap<>());
        check(logs.log().size() == Script.MAX_LOG_LINES);
        check(run("log(\"" + "x".repeat(200) + "\")", new TestHost(), new HashMap<>()).log().get(0).length() == Script.MAX_LOG_CHARS);
        // Moves are capped at a stack per call and ignore non-positive amounts.
        TestHost host = new TestHost();
        run("move(\"up\", \"down\", \"stone\", 500)\nmove(\"up\", \"down\", \"stone\", 0 - 3)", host, new HashMap<>());
        check(host.moves.equals(List.of("up>down minecraft:stone 64")));
        // Size limits of the source.
        boolean refused = false;
        try { Script.compile("x".repeat(Script.MAX_CHARS + 1)); } catch (Script.ScriptException e) { refused = true; }
        check(refused);
        refused = false;
        try { Script.compile("\n".repeat(Script.MAX_LINES + 1)); } catch (Script.ScriptException e) { refused = true; }
        check(refused);
    }

    private static void errors() throws Exception {
        String[][] bad = {
                {"let = 4", "1"}, {"let x 4", "1"}, {"if 1 then", "1"}, {"while 1 do\nlet a = 1", "2"}, {"out(\"sideways\", 1)", "1"},
                {"out(north, 1)", "1"}, {"move(\"up\", \"down\", 5, 1)", "1"}, {"x = (1 + ", "1"}, {"let a = \"text\"", "1"},
                {"foo(1)", "1"}, {"let a = 1\nlet b = 2 +\nlet c = 3", "3"}, {"else", "1"}, {"end", "1"}, {"let a = 99999999999", "1"},
                {"log(\"a\"", "1"}, {"log(\"open", "1"}, {"a = 1 @ 2", "1"}, {"let 5 = 1", "1"}, {"let if = 1", "1"}, {"move(\"up\", \"down\", \"Bad Item\", 1)", "1"},
        };
        for (String[] test : bad) {
            try {
                Script.compile(test[0]);
                throw new AssertionError("accepted: " + test[0]);
            } catch (Script.ScriptException e) {
                if (!(e.line == Integer.parseInt(test[1]) || e.line == 0)) throw new AssertionError(test[0] + " -> " + e.getMessage());
                check(e.getMessage().startsWith("line "));
            }
        }
        Script.Result divide = run("let a = 4\nlet b = 0\nout(\"up\", 5)\nlet c = a / b\nout(\"down\", 9)", new TestHost(), new HashMap<>());
        check(divide.error() != null && divide.error().contains("division by zero") && divide.error().startsWith("line 4"));
        check(run("let a = 1 % 0", new TestHost(), new HashMap<>()).error() != null);
        // Deep nesting is refused instead of overflowing the stack.
        boolean refused = false;
        try { Script.compile("let a = " + "(".repeat(500) + "1" + ")".repeat(500)); } catch (Script.ScriptException e) { refused = true; }
        check(refused);
        refused = false;
        try { Script.compile("if 1 then ".repeat(200) + "end ".repeat(200)); } catch (Script.ScriptException e) { refused = true; }
        check(refused);
    }

    private static void resources() throws Exception {
        java.nio.file.Path assets = java.nio.file.Path.of("src/main/resources/assets/jonacraft_automation");
        for (String lang : new String[] {"en_us", "de_de"}) {
            String text = java.nio.file.Files.readString(assets.resolve("lang/" + lang + ".json"));
            for (String key : new String[] {"block.jonacraft_automation.controller", "tooltip.jonacraft_automation.controller",
                    "tooltip.jonacraft_automation.controller.2", "message.jonacraft_automation.programmed",
                    "message.jonacraft_automation.rejected", "message.jonacraft_automation.empty",
                    "message.jonacraft_automation.status", "message.jonacraft_automation.error"}) {
                check(text.contains("\"" + key + "\""));
            }
        }
        for (String file : new String[] {"blockstates/controller.json", "models/block/controller.json", "models/item/controller.json",
                "textures/block/controller_side.png", "textures/block/controller_top.png"}) {
            check(java.nio.file.Files.isRegularFile(assets.resolve(file)));
        }
        java.nio.file.Path data = java.nio.file.Path.of("src/main/resources/data/jonacraft_automation");
        check(java.nio.file.Files.readString(data.resolve("recipe/controller.json")).contains("jonacraft_automation:controller"));
        check(java.nio.file.Files.readString(data.resolve("loot_table/blocks/controller.json")).contains("jonacraft_automation:controller"));
    }

    /** Random junk and random mutations of a valid script never escape as anything but a ScriptException. */
    private static void robustness() {
        Random random = new Random(20261223);
        String valid = "let a = count(\"down\", \"wheat\")\nif in(\"north\") > 0 then out(\"up\", 15) else out(\"up\", 0) end\nwhile a > 0 do a = a - 1 end\nlog(\"x\", a)\n";
        String alphabet = "abc $_0123456789()\"+-*/%<>=!,#\n\t:end if then else while do let out move log in count";
        for (int round = 0; round < 30_000; round++) {
            String source;
            if (round % 2 == 0) {
                StringBuilder junk = new StringBuilder();
                int length = random.nextInt(120);
                for (int i = 0; i < length; i++) junk.append(alphabet.charAt(random.nextInt(alphabet.length())));
                source = junk.toString();
            } else {
                StringBuilder mutated = new StringBuilder(valid);
                for (int k = 0; k < 1 + random.nextInt(4); k++) {
                    int at = random.nextInt(mutated.length());
                    if (random.nextBoolean()) mutated.deleteCharAt(at);
                    else mutated.insert(at, alphabet.charAt(random.nextInt(alphabet.length())));
                }
                source = mutated.toString();
            }
            try {
                Script script = Script.compile(source);
                Script.Result result = script.run(new TestHost(), new HashMap<>());
                check(result.steps() <= Script.MAX_STEPS);
            } catch (Script.ScriptException expected) {
                checks++;
            }
        }
    }
}

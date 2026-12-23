package io.github.codingjona.jonacraft.automation.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The controller's script language, parsed and run without any access to the host machine: no files, no network, no
 * reflection, no classes, only integers, a handful of functions and the {@link Host} the caller hands in. A run is
 * one scan of the script from top to bottom (like a PLC cycle) with a hard step budget; variables starting with
 * {@code $} persist between runs (at most {@link #MAX_PERSISTENT}), others live for one run.
 *
 * <pre>
 *   let x = count("down", "minecraft:wheat") + 2        # comment
 *   if in("north") &gt; 0 and x &lt; 64 then
 *       move("down", "east", "minecraft:wheat", 8)
 *       out("up", 15)
 *   else
 *       out("up", 0)
 *   end
 *   $ticks = $ticks + 1
 *   while $ticks &gt; 100 do $ticks = $ticks - 100 end
 *   log("ticks", $ticks)
 * </pre>
 * Statements: {@code let}/assignment, {@code if ... then ... [else ...] end}, {@code while ... do ... end},
 * {@code out(dir, n)}, {@code move(from, to, item, n)}, {@code log(...)}. Directions: north south east west up down.
 * Functions: {@code in(dir)}, {@code count(dir, item)}, {@code time()}, {@code rain()}, {@code abs}, {@code min}, {@code max}.
 * Operators: {@code + - * / %}, comparisons, {@code and or not}; true is 1, false is 0, any non-zero value is true.
 */
public final class Script {
    public static final int MAX_LINES = 200;
    public static final int MAX_CHARS = 6000;
    public static final int MAX_STEPS = 400;
    public static final int MAX_PERSISTENT = 16;
    public static final int MAX_LOG_LINES = 4;
    public static final int MAX_LOG_CHARS = 80;
    public static final long LIMIT = 1_000_000L;
    public static final Set<String> DIRECTIONS = Set.of("north", "south", "east", "west", "up", "down");

    /** What a script can touch. Implemented by the controller block; all calls are on the server thread. */
    public interface Host {
        int input(String direction);
        void output(String direction, int level);
        int count(String direction, String item);
        int move(String from, String to, String item, int amount);
        long dayTime();
        boolean raining();
    }

    public static final class ScriptException extends Exception {
        public final int line;

        public ScriptException(int line, String message) {
            super("line " + line + ": " + message);
            this.line = line;
        }
    }

    /** Outcome of one run: steps used, the log lines, and an error (null when it finished). */
    public record Result(int steps, List<String> log, String error) {}

    // ------------------------------------------------------------------ syntax tree

    private sealed interface Expr permits Num, Var, Neg, Not, Bin, Call {}
    private record Num(long value) implements Expr {}
    private record Var(String name) implements Expr {}
    private record Neg(Expr e) implements Expr {}
    private record Not(Expr e) implements Expr {}
    private record Bin(String op, Expr l, Expr r) implements Expr {}
    /** An argument of a call: a string literal or an expression. */
    private record Arg(String text, Expr expr) {}
    private record Call(String name, List<Arg> args) implements Expr {}

    private sealed interface Stmt permits Let, If, While, Out, Move, Log {}
    private record Let(int line, String name, Expr value) implements Stmt {}
    private record If(int line, Expr cond, List<Stmt> then, List<Stmt> otherwise) implements Stmt {}
    private record While(int line, Expr cond, List<Stmt> body) implements Stmt {}
    private record Out(int line, String dir, Expr level) implements Stmt {}
    private record Move(int line, String from, String to, String item, Expr amount) implements Stmt {}
    private record Log(int line, List<Arg> parts) implements Stmt {}

    private final List<Stmt> program;

    private Script(List<Stmt> program) { this.program = program; }

    // ------------------------------------------------------------------ parsing

    private record Token(String text, boolean string, boolean number, int line) {}

    public static Script compile(String source) throws ScriptException {
        if (source == null) throw new ScriptException(0, "no script");
        if (source.length() > MAX_CHARS) throw new ScriptException(0, "script is longer than " + MAX_CHARS + " characters");
        List<Token> tokens = new ArrayList<>();
        String[] lines = source.split("\r?\n", -1);
        if (lines.length > MAX_LINES) throw new ScriptException(0, "script has more than " + MAX_LINES + " lines");
        for (int i = 0; i < lines.length; i++) tokenize(lines[i], i + 1, tokens);
        Parser parser = new Parser(tokens);
        List<Stmt> body = parser.block(Set.of());
        if (!parser.atEnd()) throw new ScriptException(parser.line(), "unexpected '" + parser.peek() + "'");
        return new Script(body);
    }

    private static void tokenize(String text, int line, List<Token> out) throws ScriptException {
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (c == ' ' || c == '\t') { i++; continue; }
            if (c == '#' || (c == '/' && i + 1 < n && text.charAt(i + 1) == '/')) break;
            if (c == '"') {
                int end = text.indexOf('"', i + 1);
                if (end < 0) throw new ScriptException(line, "text is not closed");
                out.add(new Token(text.substring(i + 1, end), true, false, line));
                i = end + 1;
            } else if (Character.isDigit(c)) {
                int j = i;
                while (j < n && Character.isDigit(text.charAt(j))) j++;
                if (j - i > 9) throw new ScriptException(line, "number is too large");
                out.add(new Token(text.substring(i, j), false, true, line));
                i = j;
            } else if (Character.isLetter(c) || c == '_' || c == '$') {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(text.charAt(j)) || text.charAt(j) == '_')) j++;
                out.add(new Token(text.substring(i, j), false, false, line));
                i = j;
            } else {
                String two = i + 1 < n ? text.substring(i, i + 2) : "";
                if (two.equals("==") || two.equals("!=") || two.equals("<=") || two.equals(">=")) {
                    out.add(new Token(two, false, false, line));
                    i += 2;
                } else if ("+-*/%()<>=,".indexOf(c) >= 0) {
                    out.add(new Token(String.valueOf(c), false, false, line));
                    i++;
                } else {
                    throw new ScriptException(line, "unexpected character '" + c + "'");
                }
            }
        }
    }

    private static final Set<String> KEYWORDS = Set.of("let", "if", "then", "else", "end", "while", "do", "and", "or", "not",
            "out", "move", "log", "in", "count", "time", "rain", "abs", "min", "max", "true", "false");

    private static final class Parser {
        private final List<Token> tokens;
        private int pos;
        private int depth;

        Parser(List<Token> tokens) { this.tokens = tokens; }

        boolean atEnd() { return pos >= tokens.size(); }
        String peek() { return atEnd() ? "" : tokens.get(pos).text(); }
        int line() { return atEnd() ? (tokens.isEmpty() ? 1 : tokens.get(tokens.size() - 1).line()) : tokens.get(pos).line(); }
        private boolean at(String text) { return !atEnd() && !tokens.get(pos).string() && tokens.get(pos).text().equals(text); }
        private Token next() { return tokens.get(pos++); }
        private void expect(String text) throws ScriptException {
            if (!at(text)) throw new ScriptException(line(), "expected '" + text + "' but found '" + (atEnd() ? "end of script" : peek()) + "'");
            pos++;
        }

        List<Stmt> block(Set<String> stops) throws ScriptException {
            if (++depth > 12) throw new ScriptException(line(), "blocks are nested too deeply");
            List<Stmt> list = new ArrayList<>();
            while (!atEnd() && !(stops.contains(peek()) && !tokens.get(pos).string())) list.add(statement());
            depth--;
            return list;
        }

        Stmt statement() throws ScriptException {
            Token head = tokens.get(pos);
            int line = head.line();
            if (head.string() || head.number()) throw new ScriptException(line, "a statement cannot start with '" + head.text() + "'");
            String word = head.text();
            switch (word) {
                case "let" -> {
                    pos++;
                    Token name = atEnd() ? null : next();
                    if (name == null || !isName(name)) throw new ScriptException(line, "'let' needs a variable name");
                    expect("=");
                    return new Let(line, name.text(), expression());
                }
                case "if" -> {
                    pos++;
                    Expr cond = expression();
                    expect("then");
                    List<Stmt> then = block(Set.of("else", "end"));
                    List<Stmt> otherwise = List.of();
                    if (at("else")) {
                        pos++;
                        otherwise = block(Set.of("end"));
                    }
                    expect("end");
                    return new If(line, cond, then, otherwise);
                }
                case "while" -> {
                    pos++;
                    Expr cond = expression();
                    expect("do");
                    List<Stmt> body = block(Set.of("end"));
                    expect("end");
                    return new While(line, cond, body);
                }
                case "out" -> {
                    pos++;
                    expect("(");
                    String dir = direction();
                    expect(",");
                    Expr level = expression();
                    expect(")");
                    return new Out(line, dir, level);
                }
                case "move" -> {
                    pos++;
                    expect("(");
                    String from = direction();
                    expect(",");
                    String to = direction();
                    expect(",");
                    String item = itemName();
                    expect(",");
                    Expr amount = expression();
                    expect(")");
                    return new Move(line, from, to, item, amount);
                }
                case "log" -> {
                    pos++;
                    expect("(");
                    List<Arg> parts = new ArrayList<>();
                    do {
                        if (!atEnd() && tokens.get(pos).string()) parts.add(new Arg(next().text(), null));
                        else parts.add(new Arg(null, expression()));
                    } while (at(",") && ++pos > 0);
                    expect(")");
                    if (parts.size() > 6) throw new ScriptException(line, "log takes at most 6 parts");
                    return new Log(line, parts);
                }
                default -> {
                    if (!isName(head)) throw new ScriptException(line, "unknown statement '" + word + "'");
                    pos++;
                    expect("=");
                    return new Let(line, word, expression());
                }
            }
        }

        private boolean isName(Token token) {
            String t = token.text();
            if (token.string() || token.number() || KEYWORDS.contains(t)) return false;
            if (t.length() > 24) return false;
            for (int i = 0; i < t.length(); i++) {
                char c = t.charAt(i);
                if (!(Character.isLetterOrDigit(c) || c == '_' || (i == 0 && c == '$'))) return false;
            }
            return !Character.isDigit(t.charAt(0));
        }

        private String direction() throws ScriptException {
            if (atEnd() || !tokens.get(pos).string()) throw new ScriptException(line(), "expected a direction in quotes");
            Token t = next();
            String dir = t.text().toLowerCase(Locale.ROOT);
            if (!DIRECTIONS.contains(dir)) throw new ScriptException(t.line(), "unknown direction \"" + t.text() + "\" (north south east west up down)");
            return dir;
        }

        private String itemName() throws ScriptException {
            if (atEnd() || !tokens.get(pos).string()) throw new ScriptException(line(), "expected an item id in quotes");
            Token t = next();
            String id = t.text().contains(":") ? t.text() : "minecraft:" + t.text();
            if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || id.length() > 64) throw new ScriptException(t.line(), "bad item id \"" + t.text() + "\"");
            return id;
        }

        // expression grammar: or < and < comparison < additive < multiplicative < unary < primary
        Expr expression() throws ScriptException {
            if (++depth > 40) throw new ScriptException(line(), "expression is nested too deeply");
            Expr left = and();
            while (at("or")) { pos++; left = new Bin("or", left, and()); }
            depth--;
            return left;
        }

        private Expr and() throws ScriptException {
            Expr left = comparison();
            while (at("and")) { pos++; left = new Bin("and", left, comparison()); }
            return left;
        }

        private Expr comparison() throws ScriptException {
            Expr left = additive();
            for (String op : new String[] {"==", "!=", "<=", ">=", "<", ">"}) {
                if (at(op)) { pos++; return new Bin(op, left, additive()); }
            }
            return left;
        }

        private Expr additive() throws ScriptException {
            Expr left = multiplicative();
            while (at("+") || at("-")) { String op = next().text(); left = new Bin(op, left, multiplicative()); }
            return left;
        }

        private Expr multiplicative() throws ScriptException {
            Expr left = unary();
            while (at("*") || at("/") || at("%")) { String op = next().text(); left = new Bin(op, left, unary()); }
            return left;
        }

        private Expr unary() throws ScriptException {
            if (at("-")) { pos++; return new Neg(unary()); }
            if (at("not")) { pos++; return new Not(unary()); }
            return primary();
        }

        private Expr primary() throws ScriptException {
            if (atEnd()) throw new ScriptException(line(), "the expression is not finished");
            Token t = tokens.get(pos);
            if (t.string()) throw new ScriptException(t.line(), "text is only allowed in direction, item and log arguments");
            if (t.number()) { pos++; return new Num(Long.parseLong(t.text())); }
            if (t.text().equals("(")) { pos++; Expr inner = expression(); expect(")"); return inner; }
            switch (t.text()) {
                case "true" -> { pos++; return new Num(1); }
                case "false" -> { pos++; return new Num(0); }
                case "in" -> { pos++; expect("("); String d = direction(); expect(")"); return new Call("in", List.of(new Arg(d, null))); }
                case "count" -> {
                    pos++; expect("("); String d = direction(); expect(","); String item = itemName(); expect(")");
                    return new Call("count", List.of(new Arg(d, null), new Arg(item, null)));
                }
                case "time", "rain" -> { pos++; expect("("); expect(")"); return new Call(t.text(), List.of()); }
                case "abs" -> { pos++; expect("("); Expr a = expression(); expect(")"); return new Call("abs", List.of(new Arg(null, a))); }
                case "min", "max" -> {
                    pos++; expect("("); Expr a = expression(); expect(","); Expr b = expression(); expect(")");
                    return new Call(t.text(), List.of(new Arg(null, a), new Arg(null, b)));
                }
                default -> {
                    if (!isName(t)) throw new ScriptException(t.line(), "unexpected '" + t.text() + "'");
                    pos++;
                    return new Var(t.text());
                }
            }
        }
    }

    // ------------------------------------------------------------------ running

    private static final class Halt extends RuntimeException {
        Halt(String message) { super(message, null, false, false); }
    }

    private static final class Run {
        final Host host;
        final Map<String, Long> persistent;
        final Map<String, Long> locals = new HashMap<>();
        final List<String> log = new ArrayList<>();
        int steps;

        Run(Host host, Map<String, Long> persistent) {
            this.host = host;
            this.persistent = persistent;
        }

        void step(int line) {
            if (++steps > MAX_STEPS) throw new Halt("line " + line + ": step budget of " + MAX_STEPS + " used up");
        }
    }

    /**
     * Runs the script once. {@code persistent} holds the {@code $} variables (changed in place, at most
     * {@link #MAX_PERSISTENT}); it is only changed by statements that completed. Never throws: problems end the run
     * and are reported in {@link Result#error()}.
     */
    public Result run(Host host, Map<String, Long> persistent) {
        Run run = new Run(host, persistent);
        String error = null;
        try {
            execute(program, run);
        } catch (Halt halt) {
            error = halt.getMessage();
        } catch (RuntimeException e) {
            error = "internal error: " + e.getClass().getSimpleName();
        }
        return new Result(Math.min(run.steps, MAX_STEPS), List.copyOf(run.log), error);
    }

    private static void execute(List<Stmt> block, Run run) {
        for (Stmt statement : block) {
            switch (statement) {
                case Let let -> {
                    run.step(let.line());
                    long value = clamp(eval(let.value(), run, let.line()));
                    if (let.name().startsWith("$")) {
                        if (!run.persistent.containsKey(let.name()) && run.persistent.size() >= MAX_PERSISTENT) {
                            throw new Halt("line " + let.line() + ": more than " + MAX_PERSISTENT + " persistent variables");
                        }
                        run.persistent.put(let.name(), value);
                    } else {
                        run.locals.put(let.name(), value);
                    }
                }
                case If branch -> {
                    run.step(branch.line());
                    execute(eval(branch.cond(), run, branch.line()) != 0 ? branch.then() : branch.otherwise(), run);
                }
                case While loop -> {
                    while (true) {
                        run.step(loop.line());
                        if (eval(loop.cond(), run, loop.line()) == 0) break;
                        execute(loop.body(), run);
                    }
                }
                case Out out -> {
                    run.step(out.line());
                    long level = eval(out.level(), run, out.line());
                    run.host.output(out.dir(), (int) Math.max(0, Math.min(15, level)));
                }
                case Move move -> {
                    run.step(move.line());
                    long amount = eval(move.amount(), run, move.line());
                    if (amount > 0) run.host.move(move.from(), move.to(), move.item(), (int) Math.min(amount, 64));
                }
                case Log log -> {
                    run.step(log.line());
                    StringBuilder text = new StringBuilder();
                    for (Arg part : log.parts()) {
                        if (text.length() > 0) text.append(' ');
                        text.append(part.text() != null ? part.text() : Long.toString(eval(part.expr(), run, log.line())));
                    }
                    if (run.log.size() < MAX_LOG_LINES) {
                        run.log.add(text.length() > MAX_LOG_CHARS ? text.substring(0, MAX_LOG_CHARS) : text.toString());
                    }
                }
            }
        }
    }

    private static long clamp(long value) { return Math.max(-LIMIT, Math.min(LIMIT, value)); }

    private static long eval(Expr expr, Run run, int line) {
        run.step(line);
        switch (expr) {
            case Num n -> { return n.value(); }
            case Var v -> {
                Long value = v.name().startsWith("$") ? run.persistent.get(v.name()) : run.locals.get(v.name());
                return value == null ? 0 : value;
            }
            case Neg n -> { return -eval(n.e(), run, line); }
            case Not n -> { return eval(n.e(), run, line) == 0 ? 1 : 0; }
            case Bin b -> {
                long l = eval(b.l(), run, line);
                if (b.op().equals("and")) return l != 0 && eval(b.r(), run, line) != 0 ? 1 : 0;
                if (b.op().equals("or")) return l != 0 || eval(b.r(), run, line) != 0 ? 1 : 0;
                long r = eval(b.r(), run, line);
                return switch (b.op()) {
                    case "+" -> clamp(l + r);
                    case "-" -> clamp(l - r);
                    case "*" -> clamp(l * r);
                    case "/" -> { if (r == 0) throw new Halt("line " + line + ": division by zero"); yield l / r; }
                    case "%" -> { if (r == 0) throw new Halt("line " + line + ": division by zero"); yield l % r; }
                    case "==" -> l == r ? 1 : 0;
                    case "!=" -> l != r ? 1 : 0;
                    case "<" -> l < r ? 1 : 0;
                    case ">" -> l > r ? 1 : 0;
                    case "<=" -> l <= r ? 1 : 0;
                    case ">=" -> l >= r ? 1 : 0;
                    default -> throw new Halt("line " + line + ": bad operator");
                };
            }
            case Call c -> {
                return switch (c.name()) {
                    case "in" -> run.host.input(c.args().get(0).text());
                    case "count" -> run.host.count(c.args().get(0).text(), c.args().get(1).text());
                    case "time" -> run.host.dayTime() % 24000L;
                    case "rain" -> run.host.raining() ? 1 : 0;
                    case "abs" -> Math.abs(eval(c.args().get(0).expr(), run, line));
                    case "min" -> Math.min(eval(c.args().get(0).expr(), run, line), eval(c.args().get(1).expr(), run, line));
                    case "max" -> Math.max(eval(c.args().get(0).expr(), run, line), eval(c.args().get(1).expr(), run, line));
                    default -> throw new Halt("line " + line + ": unknown function " + c.name());
                };
            }
        }
    }
}

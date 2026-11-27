// Pocket Code: helpers for JavaScript programs run with QuickJS.
// std and os are available because qjs runs with --std.

/** Reads a line typed in the terminal, like window.prompt() in a browser. */
globalThis.prompt = function (message) {
    if (message !== undefined) {
        std.out.puts(String(message));
        std.out.flush();
    }
    const line = std.in.getline();
    return line === null ? null : line;
};

/** Python-style alias. */
globalThis.input = globalThis.prompt;

/** Minimal process object for programs written for Node.js. */
if (typeof globalThis.process === "undefined") {
    globalThis.process = {
        argv: ["qjs"].concat(typeof scriptArgs !== "undefined" ? scriptArgs : []),
        env: std.getenviron(),
        platform: "android",
        exit: (code) => std.exit(code === undefined ? 0 : code),
        stdout: { write: (s) => { std.out.puts(String(s)); std.out.flush(); return true; } },
        stderr: { write: (s) => { std.err.puts(String(s)); std.err.flush(); return true; } },
    };
}

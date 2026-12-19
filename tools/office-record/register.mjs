// Records the (args, result) of every call a web office test makes into a lib/office-<name>.ts function. Usage (cwd = the web repo, read-only):
//   OFFICE_REC_OUT=<file.jsonl> node --import <this dir>/register.mjs tests/office-model.test.mjs
// `node:test` is replaced by a sequential shim that tracks the current test name; lib/office-{model,room,workspaces,fit,engine,walk,view}.ts imported by a test are wrapped.
import { register } from "node:module";
register(new URL("./hooks.mjs", import.meta.url));

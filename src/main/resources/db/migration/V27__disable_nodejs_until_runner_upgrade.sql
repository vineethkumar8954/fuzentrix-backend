-- Judge0 CE 1.13.1 on the current DOKS cgroup-v2 node executes Python in
-- per-process isolate mode, but Node.js times out/crashes under the sandbox.
-- Keep JavaScript hidden from Practice Mode until the runner image/runtime is upgraded.
UPDATE coding_languages
SET is_active = false
WHERE identifier = 'nodejs';

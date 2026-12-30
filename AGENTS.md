# Mobile Terminal

Native Android launcher for ARM64 phones, initially Honor 30i. Keep the idle launcher lightweight. Do not add a required external Termux application.

- Java 8 language level, Android API 26+, native Android views. Manual SDK build: `python tools/build.py --java-home <JDK17>`.
- Keep projects in `files/projects`, configuration in `files/config.json`, Linux images in `files/runtime`. Runtime removal must never remove projects.
- Never execute configuration as code. Project names and archive entries must not escape their root.
- PRoot is compatibility infrastructure, NOT a security sandbox. Do not claim otherwise.
- Do not claim a command console is a PTY terminal. Full-screen OpenCode needs a proper terminal emulator and PTY.
- Keep README status and tests accurate. No feature placeholders masquerading as working actions.
- No automatic privileged operations, root, Shizuku, model requests or arbitrary remote installer execution.

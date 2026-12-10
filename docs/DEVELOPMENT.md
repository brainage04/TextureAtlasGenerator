# Development

This page covers only what differs from [Building and GameTests](https://github.com/brainage04/MinecraftModConventions/blob/main/docs/GRADLE_RUN_TASKS.md).

Run the build and GameTests with the environment variable `ALSOFT_DRIVERS=null` set, which gives OpenAL Soft its null driver so the client GameTests need no sound device. The suite is `build runAllGameTests --continue`.

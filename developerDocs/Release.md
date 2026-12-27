# How to release new app versions

## Checklist
- Create a new draft release on github. 
  - Make the automatically generated release notes more readable by sorting them and removing irrelevant information (eg Dependabot version updates)
- Test all the newly introduced features and the basic app functionality (see `10MinuteTest.md`)
- Update the app version name in `app/build.gralde.kts` and commit that to `develop` (the app version *code* will be set by the Github action)
- Add the PlayStore release notes in `playStoreReleaseNotes/<version name>`, one file per language (e.g. `en-US.txt`)
  - Shorten the Github release notes and only include the most relevant information for the end users (at most 500 characters per language)
- Merge `develop` into `main`, this will build a new app bundle and release it for internal testing on the Play Console
- Test the internal release and promote it to production if applicable (see [Promoting a release to production](#promoting-a-release-to-production))

### Release versioning
- For breaking changes, introduce an new major version (1.x.x -> 2.0.0)
- Increase the minor version (x.1.x -> x.2.0), if either there are huge new features added (based on own judgement), or when the database version changes
- For other changes, but increase the patch version (x.x.1 -> x.x.2)

### Release notes
You can use the scripts in `/scripts/releaseNotes` to sort and format the release notes for the github
and PlayStore release notes.

In Android Studio, you can copy the functions in the scripts to a scratch file and call the methods 
there (use "Interactive mode" to immediately access the returned formatted strings).

### How to add a new release
We created a github action to build, sign and deploy a new release. It is called "Create new release" and can be triggered manually or by merging / pushing to `main`.
This workflow will create a new app version in the internal testing track in the Play Console.

### Promoting a release to production
The Github action "Promote Release to Production" is triggered manually. It takes the version name, the version code
(see the Play Console or the log of "Deploy New Release") and the percentage of users who get the release.
1. Start it with "dry run" enabled. It checks whether the Play Store accepts the changes and publishes nothing.
2. Start it again with "dry run" disabled. After another check, it waits for the approval of a maintainer (environment
   `play-store-production` in the repository settings). Google may review the release before users get it.
3. To increase the rollout, start it again with a higher percentage.

The action stops if other changes of the app are still in review. A rollout can only be halted in the Play Console.

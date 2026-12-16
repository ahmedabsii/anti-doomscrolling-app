# Focus, parked

The Focus tab (two stopwatches, a daily goal and its coach) is unplugged from Sip. Nothing here is built or shipped.

- `main/` and `test/`: Focus's own files, laid out as they were under `app/src/`.
- `hooks.patch`: every line that joined Focus to the rest of the app: the tab, the "Spend this time on your goal"
  button on the cover screens, the Progress card, the last intro page, its storage and settings, its notifications
  and its debug commands.

To plug it back in, from the project root:

    cp -r parked/focus/main parked/focus/test app/src/
    git apply --3way parked/focus/hooks.patch

Then delete this folder, and build. If the app has changed a lot since, some hooks may need placing by hand.

The `focus_sessions` table stays in the database, so time already recorded is kept.

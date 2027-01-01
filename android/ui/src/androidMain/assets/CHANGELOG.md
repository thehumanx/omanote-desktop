# Changelog

What changed in omanote for Android and desktop, newest first.

<!-- The apps' changelog, shown under What's new in both apps and on omanote.com/updates. Android and desktop share one version: the top heading must match versionName in android/app/build.gradle.kts and the desktop's packageVersion and DESKTOP_VERSION. npm run audit:versions and GuideAssetsInSyncTest check it. Mark a change that's on one app only with (Android) or (desktop). -->

## Versions

### v1.3.1 [January 1, 2027]

> Writing feels better everywhere: on the canvas, in notes and in pages.

- **Write right where the bar is.** The bar on your canvas opens in place and grows as you type, with the kinds and the folder beside it. It stays open after a save, so you can add the next thing, and words you haven't saved wait for you there.
- **The keys do what you expect.** Arrows move from line to line, and Delete joins the next line. Ctrl+B, I, U, E and Shift+S style your words, and Tab moves several list items at once (Cmd on a Mac).
- **Undo for everything you write.** It works in notes and in the bar too, and takes back formatting, new lines and deleted ones (desktop).
- **Paste keeps its shape.** A list you paste is a list, headings and to-dos in Markdown become those in a page, and what you copy in omanote keeps its formatting.
- **Links you can open while writing.** Ctrl+click one on a computer, or select it and choose Open link. Long addresses take one line when you read a note.
- **Japanese, Chinese and other keyboards that build up words** no longer double your letters.
- **Notes read the way you wrote them.** Crossed-out words, mixed styles, nested lists and signs like < show as they should.
- **To-dos in pages stay themselves.** Turn one into text and back, or undo a delete, and it keeps its date, folder and tick.
- **Click or tap anywhere on a page to write.** The / menu opens under your line and works from the keyboard.
- **Nicer shared pages.** Links in a list show as the cards you chose, every address can be clicked, and your blank lines stay.
- **Pinned pages are in the sidebar,** and panels beside your day are frosted like an open folder (desktop).
- **Small things.** An open folder has a ✕, icons line up, and a paired device that's away says "Not connected".

### v1.3.0 [December 30, 2026]

> Show a page to anyone, without giving up what makes omanote private.

- **Share a page with a link.** Press the link button at the top of a page and send the link to anyone. They read it in their browser, on any phone or computer, without installing omanote.
- **It keeps up with you.** What you change on the page reaches the link by itself. Choose whether saved links show as a line, a compact row or a card.
- **It ends when you want.** Stop sharing at any time, or let the link close after 1, 7 or 30 days. A shared page says so under its title and on its card.
- **Still private.** The page is encrypted before it leaves your device, and the key is only in the link. omanote can read the title and icon, and nothing else on it.
- **Links from X look right again.** Profiles and posts show who they're from and what they say, and links saved as just "X" fill themselves in.

### v1.2.1 [December 2026]

> A careful release: what you write is safer, and your devices and calendar keep better in step.

- **What you type stays.** Closing an editor or turning your phone saves what you wrote, and a note or page too long to save is still there when you come back.
- **Changes in Google come back.** Rename, move or delete one of omanote's events in Google Calendar and it changes in omanote too.
- **Meetings remind you on time.** A meeting set in another time zone reminds you at the right hour, and guests are told about a change only once.
- **Open a link on your other device.** An open link has a button that sends it to your paired phone or computer, while omanote is open there.
- **Steadier sync.** Pairing works on Windows and on Android 8 and 9, a phone using a VPN is found, and a device whose clock is slow no longer undoes a newer edit.
- **Reminders that arrive.** omanote books them again through the day for phones that drop them (Android). On Windows and Mac they have Done and Snooze, and clicking one on Linux opens its todo (desktop).
- **Undo for a whole series.** Deleting a repeating todo can be undone wherever you do it.
- **Quicker to open on Linux.** omanote opens in a fraction of the time and no longer prints a crash message as it starts (desktop).
- **Small things.** Opening omanote twice shows the window you already have, an update shows its progress, and a video that can't play on Linux says what to install (desktop).

### v1.2.0 [December 2026]

> Your meetings, your files and your week, all in omanote.

- **Google Calendar, both ways.** Connect it in Settings and your upcoming meetings become todos on their day, which tick themselves when they're over. Your own todos and events show up in Google Calendar. It's off until you turn it on, and nothing passes through omanote.
- **Send files between your phone and computer.** Pick photos, videos or documents and they go straight across your own Wi-Fi at full size. A card on the day and a Files page show what was sent and how far along it is.
- **Your week at a glance.** Events shows seven days side by side with the hours down, meetings as tall as they last, and a click on an empty time to write a todo there (desktop).
- **Selecting text works as you'd expect.** Ctrl+A takes the whole note, a drag selects across lines, and the bold, italic and link buttons float over what you selected (desktop).
- **Settings, laid out like a folder.** Groups on the left, the details on the right (desktop).
- **Folders and tags beside your day.** They open in a panel at the right, and the sidebar stays as you left it (desktop).
- **Tap a #tag** in a note, todo or event to open everything with that tag, and use the arrow keys to pick one while you type.
- **Quicker to write.** Press / to open the composer, and paste a link into an empty note to save it as a bookmark (desktop).
- **Easier on the eye.** Selected items and cards are frosted over a background, example text is quieter, and page titles follow your phone's text size.
- **Fixes.** Two folders with the same name no longer crash the day, Open in browser no longer freezes omanote, and resizing a link no longer reloads its page (desktop).

### v1.1.0 [December 2026]

> omanote opens faster, keeps up while you type, and shows you what it's doing.

- **Faster to open.** omanote on your computer now starts in about half the time (desktop).
- **Smooth on a full day.** A long canvas scrolls without catching, and typing no longer stutters while omanote looks for a date in what you write.
- **Links on your computer, more like a browser.** Hold Back or Forward to see the pages behind or ahead, a line shows a page still loading, Copy link turns to a tick, and every button names itself when you rest the pointer on it. A link you haven't pinned shows under Open pages while it's open (desktop).
- **Folders as cards.** In gallery view, folders are frosted cards, two to a row on a wide window, and opening or closing one no longer jumps. An open folder keeps its actions at the top right (desktop).
- **Easier to read and to reach.** Faint and muted text stay readable over every background scene, and a ring shows where you are when you move around with the keyboard.
- **Calmer as things load.** A link's preview keeps its place while it arrives, pictures fade in, and site icons no longer push their row aside.
- **Small things.** A todo folder shows how many are still open; screens fade in whole; on Linux, omanote uses your own cursor and closes cleanly when it's stopped (desktop).

### v1.0.1 [December 2026]

- **Opens on Linux again.** omanote could close itself a few seconds after opening on some Linux computers. It now stays open (desktop).

### v1.0.0 [December 2026]

> omanote 1.0: a canvas for your thoughts on your phone and your computer, kept in sync over your Wi-Fi.

- **A page for each day.** Todos, notes, links, events and pages land on today's canvas in the order you save them. Jump to any day from the date, and find everything again in its own section.
- **Write it the way you'd say it.** "Pay rent on the 1st" or "gym every Monday at 7" gets its date, its repeat and its reminder.
- **Notes and pages.** A line, a list, or a full page with headings, checklists, links and pictures. Pin the ones you keep coming back to.
- **Links with previews.** Paste a link, or share it from another app on your phone (Android), and it keeps the page's title and picture. Choose Link, Compact or Card.
- **Sync on your Wi-Fi.** Pair your phone and computer once by scanning a code. Whenever both are open on the same Wi-Fi, what you write on one shows up on the other within seconds, with no account and no server, and a dot on your picture shows when the other one is connected. A page or note changed on both keeps both copies.
- **On your computer.** omanote for Windows, Mac and Linux. Links and pages open beside what you're doing, in panels you drag to the width you like; pin a link or keep a page as a tab in the sidebar. Menus where you click, keyboard shortcuts (Ctrl+Enter saves), and updates that install themselves (desktop).
- **Tags, search and insights.** Type #trip anywhere and see which tags go together; search everything, pages included; see your streak and the hours you tend to write.
- **Yours to keep.** Everything stays on your devices. Export saves it all to one file you can read without omanote, and Trash keeps deleted things for 30 days.

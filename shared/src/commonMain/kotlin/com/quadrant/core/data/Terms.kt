package com.quadrant.core.data

/**
 * What Quadrant promises, in one place.
 *
 * Shown on the phone under Settings → About → Terms and on the desktop under About. It is
 * kept here rather than in either app because a privacy promise that says two different
 * things on two machines is not a promise.
 */
object Terms {
    const val TEXT = """Quado
© 2026. All rights reserved.

YOUR THINGS ARE YOURS

Your tasks, events, notes, attachments and anything you say to Quado are written to your own devices. There is no sign up: no email, no password, no name. Nothing you put in Quado is uploaded unless you switch on sync through Quado, and even then neither Quado nor anyone working on it can read it. There is no analytics, no crash reporting, no advertising and no outside code watching you use it.

Quado runs on this device. What you type to it is answered here; it is never sent anywhere.

Found for you is off until you turn it on. On a phone, Quado then reads new notifications, after you also allow notification access in the phone's own settings; on a computer, it reads new mail in one account you connect with an app password. Both are read on the device itself, only to offer the appointments, bookings and deadlines in them, and nothing is added without your yes. The words are never sent anywhere, nothing is marked read or changed, and the app password is kept in a file only you can open on that computer. Turn it off, or disconnect the mail, any time.

Connected calendars are off until you add one. On a phone, Quado can read the calendars the phone already holds, after you allow calendar access; on any device, it can read a private calendar link you paste in. They are read on the device, straight from your calendar's own server to you, never through us. Quado only shows those events and reminds you before them; it never changes them, and they are not part of your Quado data, sync or backups. Remove a link, or switch the phone's calendars off, any time.

Syncing through a folder on storage you own goes between your machines. Sync through Quado keeps one file for your account on our server, sealed on your device with your User ID and passcode before it leaves, so we hold only scrambled data we can't open. Remove it any time under Settings, Sync. You switch each kind on yourself.

WHEN QUADO TALKS TO US

If you use Quado on one device and never buy a plan, start a trial or switch on sync through Quado, it never contacts us at all. Once you do one of those, type in a key, restore a purchase or link a second device, your devices share an anonymous Quado account so the plan can follow them. This is all our server keeps about it: a scrambled code for the account, made from your User ID and passcode on your device (those two never leave your devices); a scrambled code for each device and the last day it checked in (a device you stop using drops off after 45 days); what was paid for, and until when; your sealed sync file, if you switch on sync through Quado (we can't open it); and, while two devices link with a QR code, a sealed message only they can open, read once and deleted within 15 minutes. No names, no email addresses, no notes, no tasks, no record of what you do in the app, and no internet addresses.

On a computer you can also connect Claude, the assistant made by Anthropic, under Connections. It is off until you turn it on, and only Claude on that same computer can reach Quado. Once you have connected it, Claude can add tasks, events and notes to Quado and read what you ask it to read (never a locked note). What Claude reads from Quado is sent to Anthropic, under the terms of your own Claude account, not ours. Quado sends nothing anywhere by itself; turn the switch off and the connection closes.

The Quado browser extension, once you add it and turn on Connections, Your browser, talks only to the Quado app on the same computer, through the browser's own messaging to installed apps. It has no server and sends nothing over the internet. It adds what you type or pick on a page, with the page's address when you ask, and shows today's plan; it never deletes anything.

A key is proved on this device against a signature carried inside the app. Buying one gives our payment partner an email address, because that is where your key and receipt go. We use it to send the key, then delete it from our own records. Restore a purchase asks for that email to send you a code; we check it with our payment partner and don't keep it.

A key you type is confirmed once with our server for your account, so it can't unlock other people's devices; until then it works offline for its first week. A key already used by another account is taken off this device. The free trial is counted on a scrambled code of the device's own system id, so it can't start again by reinstalling.

Reading words from a picture or a scan uses Google's ML Kit text recognition on your device. The pictures and the words never leave it, but ML Kit itself sends Google basic device information (the model, the system version) and error codes, which Google says it uses for diagnostics and usage statistics and does not pass to anyone else.

Bought through Google Play, a plan is paid to Google under its own privacy policy. The app sends our server the purchase's token, which we check with Google to put the plan on your account. Google gets only a scrambled code for the account, never your codes, and we never get your name, email address or Google account.

To delete your account, use Settings, Sync, More options, Delete Quado account, or the page quadoai.com/delete. It removes everything our server keeps for the account at once, apart from its scrambled code for 45 days, so a linked device can't make it again, and the scrambled code of a device that used the free trial. Everything on your devices stays on them. A subscription keeps billing until you cancel it where you bought it.

THE APP ITSELF

Quado is not open source. You may use it on devices you own. You may not copy, decompile, reverse engineer, rebuild, redistribute or sell it, or make a derivative work from it, in whole or in part.

A key is a personal licence for the person named in it. Keep your data; the app stays ours.

PRICES AND CANCELLING

The price you see is exactly what you pay: no hidden fees and nothing added at checkout. A key covers the month or the year it says and then simply stops, so nothing renews behind your back and there is nothing to cancel. A plan bought through an app store renews until you cancel it in that store, which you can do at any time. Keys bought on our website cost less than in app stores because no store takes a cut. Free stays free, with no card and no end date.

THE ASSISTANT'S MODEL

On phones and computers, Quado's assistant runs on the device itself, on a version of Gemma (a model made by Google) that Dubsar LLC fine tuned for Quado. Gemma is provided under and subject to the Gemma Terms of Use found at ai.google.dev/gemma/terms. Using Quado means agreeing not to use its assistant for anything the Gemma Prohibited Use Policy (ai.google.dev/gemma/prohibited_use_policy) forbids. Those restrictions are part of these terms. Both documents are in full under Settings → Help & about → Third party licences, with everything else Quado is built from.

NO WARRANTY

Quado is provided as it is, without warranty of any kind. Keep backups (Settings has them) and do not rely on it alone for anything you cannot afford to lose."""
}

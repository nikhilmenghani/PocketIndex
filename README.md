# PocketIndex 0.3.0

Android 11+ development build. The library starts empty and opens directly to search. This version has **no app lock**. Anyone using the unlocked phone can read or export its records. Use sample records during development.

## Search the two GitHub backups

The GitHub field accepts a raw fine-grained or classic personal access token, or one Gradle property line such as `g_token=VALUE` or `g_token: "VALUE"`. Only the value is used. Do not paste the entire properties file. Classic tokens may grant write access to other private repositories. Use a dedicated read-only token whenever possible. No desktop token is automatically copied or embedded.

1. In [GitHub fine-grained tokens](https://github.com/settings/personal-access-tokens/new), choose resource owner `nikhilmenghani`, **Only select repositories** and select **PersonalBackup** and **CorporateBackup**. Choose **Contents → Read-only**, leave other optional permissions unset and set an expiry. Use a separate token for each device. Never use a publishing token in this app.
2. In PocketIndex, tap **GitHub**, enter the token and choose **Connect and index**. No credentials or personal documents ship in the APK. Only the two fixed repositories' main branches are queried. No login prompt or app lock is added. The access token and file index are encrypted together in private app storage. Anyone with access to the unlocked app can browse and retrieve files. GitHub permissions apply to whole repositories, even folders the app skips.
3. Search across both repositories and local records. Try `Nikhil passport`, `T4 2023`, or `CorporateBackup`. This searches file and folder names, local notes, references and saved OCR text. Remote document contents are not automatically scanned. Tap a remote match to fetch that version, then preview, export or choose **Read text** to index the first five pages of an image or unlocked PDF. Office files require export to a compatible viewer.
4. Use **GitHub → Refresh both repositories** to pull updated paths. Refresh is manual. A failed refresh keeps the old index. Only pushed content is visible. When a document changes, its new version appears separately from a saved local copy. Disconnect clears the remote index and token, preserving local copies. Revoke the token on GitHub separately.

The index covers supported PDF, image, Office, text and CSV files up to 24 MiB. Hidden paths, credential and password paths, YAML, Git LFS content, symlinks and videos are excluded from retrieval. Filename filtering cannot detect every sensitive file. No repository writes are supported. GitHub authenticates via HTTPS and the app verifies the Git blob ID before importing.

## Settings

Open **Settings** on the library screen to toggle **Skip books**, enter folders to skip and enter extensions to skip. Folder names and paths ignore case and match complete path segments. Extensions can use `pdf`, `.pdf` or `*.pdf`. Save to apply the settings immediately to GitHub results and future downloads, local imports and encrypted PC bundles. The encrypted import settings persist on this device. Choose **Follow device**, **Light** or **Dark** under Appearance. The theme is saved separately and updates the library, forms and dialogs. Existing local documents stay searchable and are not removed. Clear the fields and turn off Skip books to restore the previous import behavior.

Skip books recognizes Books, eBooks and E-Books folders and common ebook extensions. It cannot classify arbitrary PDFs by content. Android's local file picker exposes a filename rather than its original folder path, so folder rules require GitHub paths or the source path carried in a PC bundle. Extension rules work for all imports. GitHub's supported file types and 24 MB size limit still apply.

## On Android

- Tap **+ Record** for an entry without a file. Enter an identifying title, category, number or booking reference and notes. Save the record.
- For an attachment, start with **Import → Documents or scans**. Use the system picker to choose files from Downloads or a scanning app's exported files. Long press for multiple selection. This copies files, up to 24 MiB each, into the library. Exact duplicate files are skipped. Import a new file first and edit its details afterwards. Existing records cannot have attachments appended.
- Tap a record and save any edits before opening **Read text**. This indexes the first five pages of an unlocked PDF or an image using the bundled Latin-script ML Kit model. Check numbers against the original. Recognition can misread characters. Manual references are searchable even when OCR fails. Other file types support storage and export only.
- Search by title, category, file name, reference, notes or indexed text. Case, spaces and punctuation are ignored. Searching Aadhaar or Aadhar matches both spellings. Use Show more to browse further matches.
- **Preview** displays images and PDF pages. **Save copy** writes the original bytes to a location you select. This exported copy is outside PocketIndex protection.
- Use account nicknames, login IDs, password manager entry names and card last four only. Do not enter passwords, CVVs, PINs or recovery codes. Notes are free text, with no automatic redaction. Imported files and OCR may contain sensitive numbers.

## From Windows

For a transfer without a password, copy selected documents by USB to the phone, then use **Import → Documents or scans**. Files left in Downloads remain readable outside the app.

Run [Open PocketIndex.cmd](desktop/Open%20PocketIndex.cmd) for the encrypted companion. It looks for PersonalBackup and CorporateBackup alongside the android directory, lists supported file paths locally, and excludes credential folders and YAML. It does not sync changes or alter the source files. Choose files for one person and category. Include identifying tags such as a name or trip reference. Changing the search resets the selection.

1. Enter a unique transfer passphrase of at least 16 ASCII characters. This protects the transferable file independently of the Android library.
2. **Save encrypted file** creates a .pidx for offline transfer. **Host private link** temporarily serves only the encrypted bundle on the selected private IPv4 interface. Choose the Wi-Fi address reachable from the phone. The link expires after a download or five minutes. Closing the window stops the service. Use trusted networks only. No port forwarding or public hosting. HTTP does not hide traffic metadata or authenticate the server. Keep the passphrase separate and enter it only in the companion and PocketIndex.
3. Open the link on the phone or copy the .pidx by USB. Choose **Import → Encrypted PC bundle** and enter the transfer passphrase. For a passport download, select only the intended passport file before creating the link, then use **Save copy** in the imported record if a separate PDF is needed.

## Storage and build

Records and attachments are encrypted with AES-GCM under an app key wrapped by Android Keystore. Device authentication is not required to use that key in this build. Internet permission enables the read-only GitHub integration. Android backups and screenshots are disabled. Clearing app data, losing the device key or uninstalling can permanently destroy local records. Keep originals. Manual edits are local only. This prototype has not undergone an independent security review.

Use JDK 17, Android SDK 36 and the Gradle wrapper. Run `gradlew.bat assembleDebug`. This development variant uses the local debug signing key with debugging disabled. Retain that key to update in place. The companion uses Python 3.10+, Tk and cryptography. Its Windows launcher prefers the bundled runtime on this PC and falls back to Python on PATH.

For synthetic transfer tests run `python desktop/test_transfer.py` with a JDK on PATH. The test uses no real records.


## Release process

Use the existing local signing environment to preserve the installed app identity. The debug signing key is for private development only. It never goes to GitHub. For each version:

1. Increment versionCode and versionName, update the heading, test, commit, and push main. Run `gradlew.bat testDebugUnitTest assembleDebug` on the signing machine.
2. Create a GitHub draft release with a new tag name such as `v0.2.0` and the exact full commit SHA as target_commitish. Attach the signed build as `PocketIndex-0.2.0.apk`, using the matching version.
3. Push a lightweight tag pointing to that SHA. The Android release workflow independently builds and tests, validates the staged APK's package, version and pinned signing certificate, attaches its SHA-256 checksum and publishes. The CI build uses a temporary key and is never distributed. The workflow can also be run manually with an existing tag and matching draft. It does not establish binary reproducibility.

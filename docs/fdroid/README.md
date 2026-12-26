# Add Polaris Browser (com.polaris.browser)

Proposed file for fdroid/fdroiddata: `metadata/com.polaris.browser.yml`.

Polaris Browser is a WebView browser for Android 10 and newer with tab groups, a reader mode, site protection and local backups. Fastlane metadata is in en-US, ru-RU and es-ES.

The initial build is pinned to commit 7ea4b5c55f09d542e4dd811555736a74cc494a15. The earlier v2.39 tag predates the F-Droid build option. Future update checks match stable version tags only.

Build with `-Pfdroid=true`. This produces an unsigned APK without the GitHub updater or package installation permission. Astra is disabled. The browser supports configurable search providers, filter list downloads and user-installed scripts. See ASSETS.md, LICENSE and THIRD_PARTY_NOTICES.md in the pinned source for licensing.

Local checks passed with fdroid lint and fdroid scanner on the source and unsigned APK. F-Droid signing is requested.

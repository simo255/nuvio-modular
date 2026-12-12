# Build and test an extension

To export all six examples without hosting or GitHub access, run the following from the project root with the developer tool dependencies installed. Supply a new output directory.

```sh
node extension-developer-tools/export-repository.mjs --local local-packages
```

On Windows, run `./local-packages/stage-tv.ps1 -Serial YOUR_TV_SERIAL -Package iptv` to stage a package. Open Extensions and select **Review package from ADB** on the TV. This requires a debuggable Full build. The helper makes no network publication and stages one package at a time.

Use Node 20 or newer. Copy `extension-sdk/`, the contents of `extension-developer-tools/template/`, and the four tool files `extension.mjs`, `marketplace.mjs`, `package.json` and `package-lock.json` under their original `extension-developer-tools/` directory into an independent folder or Git repository. The reference packages each contain a separate manifest and JS bundle and can be copied the same way.

```sh
npm ci --ignore-scripts --prefix extension-developer-tools
node extension-developer-tools/extension.mjs pack .
node extension-developer-tools/extension.mjs verify .
```

Change the extension ID, metadata and contributions, then register every declared screen. The TypeScript declarations work in JS with a triple-slash reference. For TypeScript or dependencies, produce a single browser-compatible script (IIFE or plain JS), keep it under 128 KiB, and point `entry` at it. Runtime imports such as `require` and `import` are unavailable.

For a signed package, generate a P-256 key using your usual signing tools and pass the private PEM path as the final argument to `pack`. Store the private key outside the repo. Publish the manifest, script and binary signature together. Keep the same signing identity and increment the SemVer version on updates.

In a Full debug APK, the primary profile can select **Extensions → Import development package** from the document picker. Generate the file with the following command. Import again after incrementing the version. The sandbox, validation and permission prompt are the same for development packages.

```sh
node extension-developer-tools/extension.mjs local . > my-extension.nuvio.json
```

On TVs without a document picker, build Full debug with `-Pdebuggable=true`. With the test TV selected in ADB, run the following from a POSIX shell or cmd.exe, using the default debug application ID.

```sh
adb shell run-as com.nuviodebug.com mkdir -p cache
adb shell -T run-as com.nuviodebug.com tee cache/extension.nuvio.json < my-extension.nuvio.json > /dev/null
```

In cmd.exe use `NUL` instead of `/dev/null`. Select **Extensions → Installed → Review package from ADB**. Check the publisher, permissions and version before approving. The file is in the app's private cache and can be evicted. Staging never enables or installs an extension by itself.

For installation over GitHub, commit the remote package yourself and enter the GitHub repository root or raw manifest URL in **Extensions → Installed**. Review the source, publisher key and permission origins when approving. Use **Check for update** after publishing a new version. Record breaking capabilities as a new API contract and use capability discovery to migrate older installations.

For bridge failures, use Logcat tag `NuvioExtensions`, check the manifest relationship constraints, and inspect the permission and origin list. The local tests simulate the capability replies. Real storage, network, navigation and playback require the APK and a compatible sandbox.

# Community marketplaces

An index is a static JSON document served over public HTTPS. See the [marketplace schema](../extension-sdk/marketplace.schema.json). The app stores up to eight added index URLs and allows listing search, category filtering, and a direct package review. Repository indexes are capped at 96 KiB and 80 listings. The app shows cached results for the current marketplace session when refresh fails.

```sh
node extension-developer-tools/marketplace.mjs https://raw.githubusercontent.com/OWNER/REPO/main/reference-extensions/ "Reference Extensions" reference-extensions/hello-nuvio reference-extensions/calendar > index.json
```

Enter the HTTPS URL of the published index under **Extensions → Marketplace → Add repository**. Adding a repository is independent of approving an extension. Listings are advertisements. Each installation re-fetches and validates the package, checks that its ID matches the listing, and presents its own source and permissions. A signature checked against a package-supplied key establishes continuity for updates once the user approves the installation. Community repository names do not certify a publisher.

The index format can be used unchanged for a curated catalogue. This checkout does not ship a default hosted catalogue or a centrally managed verified-publisher roster.

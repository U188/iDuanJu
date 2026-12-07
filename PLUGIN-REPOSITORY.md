# External plugin repository

Third-party plugin source and `.idjplugin` packages live in the sibling repository `/home/ubuntu/iDuanJu-plugins`. The application repository intentionally contains no plugin source or generated package directory and does not bundle these packages.

Set `IDJ_PLUGIN_REPO` to the absolute path of the plugin repository when running optional external package acceptance tests:

```bash
export IDJ_PLUGIN_REPO=/home/ubuntu/iDuanJu-plugins
```

The external repository layout is:

- `sources/`: plugin source, manifests, tests, and notes.
- `packages/`: generated `.idjplugin` files.
- `tools/pack-plugins.py`: package builder.
- `artifacts/`: local QA outputs and validation records.

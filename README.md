# PluginUpdater

[![Minecraft](https://img.shields.io/badge/Minecraft-1.20%2B-brightgreen)](https://www.minecraft.net/)
[![Java](https://img.shields.io/badge/Java-17-orange)](https://www.java.com/)
[![Platform](https://img.shields.io/badge/Platform-Paper-blue)](https://papermc.io/)

**PluginUpdater** is a Minecraft server plugin that checks installed plugins for available updates and lets server administrators download and apply them directly from the server.

It also creates backups before replacing plugin files, allowing previous versions to be restored if needed.

[English](README.md) | [Español](README-es.md)

## Features

- Check installed plugins for available updates.
- View available updates before applying them.
- Update individual plugins or all available updates.
- Check compatibility with the server's Minecraft version and configured loaders.
- Filter updates to stable releases.
- Verify downloaded files using SHA-512 hashes.
- Automatically back up existing plugin files before updating.
- Restore previously backed-up plugin files.
- Configure how many backups are kept for each plugin.

## Requirements

- Java 17 or newer.
- A Minecraft server running Paper or a compatible Bukkit-based platform.

## Installation

1. Download the latest PluginUpdater JAR.
2. Place it in your server's `plugins` folder.
3. Start or restart your server.
4. Edit `plugins/PluginUpdater/config.yml` if you want to change the default settings.

## Commands

The main command is `/pluginupdater`. You can also use `/pu` or `/pupdate`.

| Command                | Description                                |
| ---------------------- | ------------------------------------------ |
| `/pu check`            | Check for available updates.               |
| `/pu list`             | Show the updates found in the last check.  |
| `/pu update <plugin>`  | Update a specific plugin.                  |
| `/pu update all`       | Update all plugins with available updates. |
| `/pu restore <plugin>` | Restore the latest backup of a plugin.     |

A server restart is required after applying an update or restoring a plugin.

## Permissions

| Permission              | Description                 | Default |
| ----------------------- | --------------------------- | ------- |
| `pluginupdater.command` | Access the main command.    | OP      |
| `pluginupdater.check`   | Check and list updates.     | OP      |
| `pluginupdater.update`  | Download and apply updates. | OP      |
| `pluginupdater.restore` | Restore plugin backups.     | OP      |

## Configuration

The default configuration is:

```yaml
config-version: 1

# Timeout in seconds for API requests.
timeout-seconds: 15

# Only offer stable releases.
stable-only: true

# Loaders used for compatibility checks.
loaders:
  - paper
  - spigot
  - bukkit

# Minecraft version override.
# Leave empty to detect the server version automatically.
game-version: ""

# Number of backups to keep per plugin.
# Use -1 to keep all backups.
backups-to-keep: 5
```

### Configuration options

| Option            | Description                                      |
| ----------------- | ------------------------------------------------ |
| `timeout-seconds` | HTTP request timeout.                            |
| `stable-only`     | Whether to only consider stable releases.        |
| `loaders`         | Loaders used when checking compatibility.        |
| `game-version`    | Minecraft version used for compatibility checks. |
| `backups-to-keep` | Maximum number of backups kept per plugin.       |

## Backups

Before applying an update, PluginUpdater saves the existing JAR file in its backup directory:

```text
plugins/
└── PluginUpdater/
    └── backups/
        └── PluginName/
            └── PluginName-20261218-120000.jar
```

Backups are stored separately for each plugin.

To restore the most recent backup, use:

```text
/pu restore <plugin>
```

After restoring, restart the server to load the restored version.

## Update providers

The current implementation uses Modrinth to check for plugin updates.

Additional providers may be supported in future versions.

## Building

PluginUpdater uses Maven.

Clone the repository and run:

```bash
git clone <repository-url>
cd PluginUpdater
mvn clean package
```

The compiled JAR will be available in:

```text
target/
```

## Contributing

Contributions, suggestions, and bug reports are welcome. Feel free to open an issue or submit a pull request.

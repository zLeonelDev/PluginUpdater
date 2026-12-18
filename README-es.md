# PluginUpdater

[![Minecraft](https://img.shields.io/badge/Minecraft-1.20%2B-brightgreen)](https://www.minecraft.net/)
[![Java](https://img.shields.io/badge/Java-17-orange)](https://www.java.com/)
[![Platform](https://img.shields.io/badge/Platform-Paper-blue)](https://papermc.io/)

**PluginUpdater** es un plugin para servidores de Minecraft que permite buscar actualizaciones de los plugins instalados y descargarlas directamente desde el servidor.

También crea respaldos antes de reemplazar los archivos, permitiendo restaurar versiones anteriores cuando sea necesario.

[English](README.md) | [Español](README-es.md)

## Características

- Buscar actualizaciones de los plugins instalados.
- Consultar las actualizaciones disponibles antes de aplicarlas.
- Actualizar plugins individualmente o todos a la vez.
- Comprobar la compatibilidad con la versión de Minecraft y los loaders configurados.
- Filtrar actualizaciones para obtener únicamente versiones estables.
- Verificar archivos mediante hashes SHA-512.
- Crear respaldos automáticos antes de actualizar.
- Restaurar archivos de plugins respaldados anteriormente.
- Configurar cuántos respaldos conservar por plugin.

## Requisitos

- Java 17 o superior.
- Un servidor Minecraft con Paper o una plataforma compatible con Bukkit.

## Instalación

1. Descarga la última versión del JAR de PluginUpdater.
2. Colócalo en la carpeta `plugins` de tu servidor.
3. Inicia o reinicia el servidor.
4. Modifica `plugins/PluginUpdater/config.yml` si deseas cambiar la configuración predeterminada.

## Comandos

El comando principal es `/pluginupdater`. También puedes utilizar `/pu` o `/pupdate`.

| Comando                | Descripción                                                    |
| ---------------------- | -------------------------------------------------------------- |
| `/pu check`            | Buscar actualizaciones disponibles.                            |
| `/pu list`             | Mostrar las actualizaciones encontradas en la última búsqueda. |
| `/pu update <plugin>`  | Actualizar un plugin específico.                               |
| `/pu update all`       | Actualizar todos los plugins con actualizaciones disponibles.  |
| `/pu restore <plugin>` | Restaurar el último respaldo de un plugin.                     |

Es necesario reiniciar el servidor después de aplicar una actualización o restaurar un plugin.

## Permisos

| Permiso                 | Descripción                          | Predeterminado |
| ----------------------- | ------------------------------------ | -------------- |
| `pluginupdater.command` | Acceder al comando principal.        | OP             |
| `pluginupdater.check`   | Buscar y listar actualizaciones.     | OP             |
| `pluginupdater.update`  | Descargar y aplicar actualizaciones. | OP             |
| `pluginupdater.restore` | Restaurar respaldos de plugins.      | OP             |

## Configuración

La configuración predeterminada es:

```yaml
config-version: 1

# Tiempo de espera en segundos para las solicitudes API.
timeout-seconds: 15

# Ofrecer únicamente versiones estables.
stable-only: true

# Loaders utilizados para comprobar compatibilidad.
loaders:
  - paper
  - spigot
  - bukkit

# Sobrescribir la versión de Minecraft.
# Déjalo vacío para detectar la versión automáticamente.
game-version: ""

# Cantidad de respaldos que se conservarán por plugin.
# Utiliza -1 para conservar todos.
backups-to-keep: 5
```

### Opciones de configuración

| Opción            | Descripción                                                  |
| ----------------- | ------------------------------------------------------------ |
| `timeout-seconds` | Tiempo máximo de espera de las solicitudes HTTP.             |
| `stable-only`     | Indica si se deben considerar únicamente versiones estables. |
| `loaders`         | Loaders utilizados para comprobar compatibilidad.            |
| `game-version`    | Versión de Minecraft utilizada para las comprobaciones.      |
| `backups-to-keep` | Cantidad máxima de respaldos conservados por plugin.         |

## Respaldos

Antes de aplicar una actualización, PluginUpdater guarda el archivo JAR existente en su directorio de respaldos:

```text
plugins/
└── PluginUpdater/
    └── backups/
        └── PluginName/
            └── PluginName-20261218-120000.jar
```

Los respaldos se almacenan por separado para cada plugin.

Para restaurar el respaldo más reciente, utiliza:

```text
/pu restore <plugin>
```

Después de restaurarlo, reinicia el servidor para cargar la versión recuperada.

## Proveedores de actualizaciones

La implementación actual utiliza Modrinth para consultar actualizaciones de plugins.

En futuras versiones se podrán incorporar proveedores adicionales.

## Compilación

PluginUpdater utiliza Maven.

Clona el repositorio y ejecuta:

```bash
git clone <repository-url>
cd PluginUpdater
mvn clean package
```

El JAR compilado estará disponible en:

```text
target/
```

## Contribuciones

Las contribuciones, sugerencias y reportes de errores son bienvenidos. Puedes abrir un issue o enviar un pull request.

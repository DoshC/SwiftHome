<div align="center">

<img src="docs/assets/logo.svg" width="112" alt="Logo de SwiftHome" />

# SwiftHome

**Un launcher rápido, ligero y respetuoso con tu privacidad para Android TV y Google TV.**

[![Build](https://github.com/DoshC/SwiftHome/actions/workflows/build.yml/badge.svg)](https://github.com/DoshC/SwiftHome/actions/workflows/build.yml)
[![Licencia: GPL v3](https://img.shields.io/badge/Licencia-GPLv3-4F8CFF.svg)](LICENSE)
![Plataforma](https://img.shields.io/badge/plataforma-Android%20TV%20%7C%20Google%20TV-0B0D12)

[English](README.md) · Español

</div>

---

SwiftHome sustituye la pantalla de inicio de tu tele por una que abre al instante, no estorba y va fluida incluso en teles económicas con **2 GB de RAM**. Sin anuncios, sin cuentas y sin rastreo: todo se queda en tu dispositivo.

> [!NOTE]
> SwiftHome está en **desarrollo temprano**. Habrá funciones pendientes y cambios importantes hasta la versión `1.0`.

## ✨ Funciones

| | Función | Estado |
|---|---|:---:|
| ⚡ | Kotlin nativo, sin frameworks pesados: consumo mínimo de memoria | ✅ |
| 🔎 | Barra de búsqueda encima de tus apps | ✅ |
| 📺 | Banners e iconos de TV para cada app instalada | ✅ |
| 🎨 | 5 plantillas: Minimalista, Clásico, Moderno, Premium, Gamer (tecla MENÚ para cambiar) | ✅ |
| 🧲 | Coloca las apps donde quieras con el mando | 🚧 |
| 🗂️ | Filas personalizadas (*Streaming*, *Deportes*, *Juegos*…) | 🚧 |
| 🎬 | Filas de pósters con recomendaciones y *Seguir viendo* de tus apps | 🗓️ |
| 🧠 | *Para ti ahora*: sugerencias locales según cuándo usas cada app | 🗓️ |
| 🎨 | Temas, tamaño de iconos, fondo y reloj desde la propia tele | 🗓️ |
| 🪶 | Modo ligero para equipos modestos | 🗓️ |
| 🌐 | Inglés y español | ✅ |

✅ disponible · 🚧 en progreso · 🗓️ planeado

## 🚀 El rendimiento, primero

- **Objetivo:** menos de 70 MB de RAM y arranque en frío por debajo de 500 ms en un equipo de 2 GB.
- Vistas nativas de Android + `RecyclerView`, sin AppCompat, Compose ni Leanback.
- Animaciones de foco por GPU.
- Nada se ejecuta en segundo plano mientras usas otra app.
- Cada versión se mide en hardware modesto real. Ver [docs/PERFORMANCE.md](docs/PERFORMANCE.md).

## 🔒 Privacidad

- Sin permiso de internet, sin analíticas, sin cuentas.
- Las sugerencias por uso se calculan y guardan **solo en tu tele**, se pueden desactivar y borrar con un botón.

## 📦 Instalación

1. Descarga el último `SwiftHome-x.y.z.apk` desde [Releases](https://github.com/DoshC/SwiftHome/releases).
2. Instálalo en tu tele (con *Downloader*, un USB o `adb install SwiftHome.apk`).
3. Pulsa **Inicio** y elige **SwiftHome** como app de inicio predeterminada.

## 🛠️ Compilar desde el código

Necesitas **JDK 17** y el **Android SDK** (plataforma 36).

```bash
git clone https://github.com/DoshC/SwiftHome.git
cd SwiftHome
./gradlew assembleDebug
```

## 🗺️ Hoja de ruta

- [x] Proyecto, CI, fila de apps, barra de búsqueda
- [ ] **Diseño libre con cuadrícula invisible**: apps en cualquier casilla, huecos libres, modo editar que encaja solo, tamaños 1x1 / 2x1 / 2x2, las demás se apartan, restablecer y exportar/importar diseño
- [ ] Filas personalizadas
- [ ] Categorías en fila **o** cuadrícula, reordenar apps dentro de cada una
- [ ] Menú de app: info, desinstalar, forzar cierre, ocultar
- [ ] Fondo de pantalla propio (funciona en teles sin `WallpaperManager`)
- [ ] Reloj, sonidos de navegación opcionales, acceso rápido a Ajustes de Android
- [ ] Soporte para apps instaladas a mano (no TV)
- [ ] Botón Inicio en Google TV (servicio de accesibilidad opcional)
- [ ] Pantalla de ajustes (tema, tamaño de iconos, apps ocultas)
- [ ] Filas de recomendaciones y *Seguir viendo*
- [ ] Sugerencias locales *Para ti ahora*
- [ ] Modo ligero, primera versión pública, envío a F-Droid

## 🤝 Contribuir

¡Las contribuciones son bienvenidas! Lee [CONTRIBUTING.md](CONTRIBUTING.md) y el [Código de Conducta](CODE_OF_CONDUCT.md).

## 📄 Licencia

SwiftHome es software libre bajo la [GNU General Public License v3.0](LICENSE).

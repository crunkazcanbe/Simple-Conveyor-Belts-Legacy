# Simple Conveyor Belts Legacy - NOTICE

This is an **unofficial** Minecraft 1.12.2 (Forge / Cleanroom) port of
**Simple Conveyor Belts** by **Rearth** - original: https://github.com/Rearth/SimpleBelts
(Modrinth: https://modrinth.com/mod/simple-conveyor-belts).
It is not made, endorsed or supported by Rearth. Please report port bugs to the port, not upstream.

## Licence
The original code and assets are licensed under **Creative Commons Attribution 4.0 International (CC BY 4.0)**,
https://creativecommons.org/licenses/by/4.0/ (full text in `LICENSE`).
This port is also released under CC BY 4.0.

## Changes (this work was modified)
- Code rewritten for Minecraft 1.12.2 Forge APIs (Java 8), based on upstream branch `26.1.2` (Simple Belts 0.2.x + mk2 belt).
- Block/item models and textures copied from upstream; item definitions and lang converted to 1.12 formats.
- Recipes adapted to 1.12 items (copper ingot via ore dictionary with iron fallback; dried kelp -> leather).
- Sounds: 1.12 has no pointed-dripstone / breeze sounds, vanilla stand-ins are used.
- Entity collisions use the Forge `GetCollisionBoxesEvent` instead of a mixin.
- FTB Filters support removed (mod does not exist on 1.12.2).

## Third-party credit kept from upstream
Conveyor textures are based on modified assets from malcolmriley's unused-textures repo
(https://github.com/malcolmriley/unused-textures).

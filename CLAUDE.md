# BackTecnophones

## Flujo de git: historial lineal

- **No se usan pull requests.** Los cambios se commitean en `develop` y se suben directo.
- **No se hace `git merge`** ni se crean commits de merge, en ninguna rama. El historial tiene que ser lineal.
- **Pasar cambios a `main`** (lo que se publica): con `git cherry-pick` de los commits que se van a publicar. `main` no lleva todo lo de `develop`: hay cambios que esperan para publicarse.
- **Traer cambios del remoto o actualizar una rama:** con `git pull --rebase` o `git rebase`, nunca con un pull que genere merge.
- Si un cambio del front depende del back, se publica primero el back (FrontTecnophones).

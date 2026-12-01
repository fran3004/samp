# Guía de Despliegue de SAMP (Render + Supabase + GitHub Actions)

Esta guía describe paso a paso cómo desplegar **SAMP — Sistema Automatizado de Mejores Precios** en producción sobre infraestructura gratuita y reproducible:

- **Aplicación web (monolito Spring Boot 3.5.16 + Java 25 LTS + Thymeleaf):** [Render](https://render.com) mediante Docker (`Dockerfile` + `render.yaml`).
- **Base de datos relacional (`PostgreSQL 17 + pgvector`):** [Supabase](https://supabase.com) en región `us-east-1` (`fwdjrtmmiqsurxgeruee`), usada como PostgreSQL estándar por JDBC + Flyway (`V1`–`V5`).
- **Ingesta programada cada 6 horas (`--spring.profiles.active=scraper`):** GitHub Actions (`.github/workflows/scraper.yml`).

---

## Arquitectura de despliegue

```mermaid
flowchart LR
    U["Usuario / Navegador"] -->|HTTPS| R["Render Web Service\n(Docker: eclipse-temurin:25-jre)\nsamp-web"]
    R -->|JDBC SSL\nSession Pooler IPv4| DB[("Supabase PostgreSQL 17\n+ pgvector (us-east-1)")]
    R -->|API REST / Vision| G["Gemini API\n(o MockAiProvider)"]
    GH["GitHub Actions\nscraper.yml (cada 6h)"] -->|JDBC SSL\nSession Pooler IPv4| DB
    GH -->|Scraping ético\nrobots.txt| T["Tiendas Colombia\n(Falabella, Amazon, AliExpress,\nMercado Libre, Temu)"]
```

---

## Paso 1: Verificar y obtener credenciales de Supabase (IPv4 Session Pooler)

> **Importante sobre IPv4 vs IPv6:** Tanto **Render (plan Free)** como los runners `ubuntu-latest` de **GitHub Actions** operan únicamente sobre **IPv4**. El host directo de Supabase (`db.<ref>.supabase.co:5432`) suele resolver solo por IPv6 y fallaría con `Network is unreachable`. Por ello, en Render y GitHub Actions **debes usar el Session Pooler IPv4**.

1. Entra al proyecto de SAMP en el panel de **Supabase** (`us-east-1`).
2. Haz clic en **Connect** (parte superior) → pestaña **Connection String** → selecciona **Session pooler** (puerto `5432`, compatible con sentencias preparadas de Hibernate y migraciones Flyway).
3. Anota los 3 valores para las variables de entorno:
   - `SAMP_DB_URL`:
     ```text
     jdbc:postgresql://aws-0-us-east-1.pooler.supabase.com:5432/postgres?sslmode=require
     ```
     *(Reemplaza `aws-0-us-east-1` por el host exacto que te muestre tu panel de Supabase en **Session pooler**).*
   - `SAMP_DB_USERNAME`:
     ```text
     postgres.fwdjrtmmiqsurxgeruee
     ```
   - `SAMP_DB_PASSWORD`: la contraseña de base de datos de tu proyecto en Supabase.
4. Verifica en **SQL Editor** que las 5 migraciones Flyway (`V1`–`V5`) ya estén aplicadas (o deja que Flyway las aplique al primer arranque; `baseline-on-migrate: true` con `baseline-version: 5` protege las tablas ya existentes):
   ```sql
   SELECT version, description, success FROM flyway_schema_history ORDER BY installed_rank;
   SELECT code, name, data_kind, active FROM stores ORDER BY code;
   ```

---

## Paso 2: Desplegar la aplicación web en Render con `render.yaml`

El repositorio incluye el Blueprint [`render.yaml`](../../render.yaml) y un [`Dockerfile`](../../Dockerfile) multi-etapa optimizado para **Java 25 LTS** y el límite de 512 MB de RAM de Render Free (`-XX:MaxRAMPercentage=75.0`, usuario no-root `samp`, y `.dockerignore`).

1. Inicia sesión en [dashboard.render.com](https://dashboard.render.com) con tu cuenta de GitHub.
2. Haz clic en **New +** → **Blueprint**.
3. Selecciona el repositorio **`fran3004/samp`** (rama **`main`**).
4. Render leerá automáticamente `render.yaml` y creará el servicio **`samp-web`** (`runtime: docker`, región `virginia`, `healthCheckPath: /actuator/health`).
5. Antes de confirmar el despliegue, completa los **4 secretos** marcados con `sync: false`:

| Variable | Obligatoria | Ejemplo / Valor |
|---|---|---|
| `SAMP_DB_URL` | Sí | `jdbc:postgresql://aws-0-us-east-1.pooler.supabase.com:5432/postgres?sslmode=require` |
| `SAMP_DB_USERNAME` | Sí | `postgres.fwdjrtmmiqsurxgeruee` |
| `SAMP_DB_PASSWORD` | Sí | *(tu contraseña de Supabase)* |
| `GEMINI_API_KEY` | Opcional | *(tu clave de Google AI Studio; si se deja vacía, SAMP usa `MockAiProvider` sin error)* |

Las demás variables (`SAMP_AI_PROVIDER`, `SAMP_AI_MODEL`, `SAMP_DEFAULT_CURRENCY=COP`, `SAMP_DEFAULT_LOCALE=es-CO`, `SAMP_THYMELEAF_CACHE=true`, `SAMP_DB_POOL_SIZE=5`) ya vienen preconfiguradas en `render.yaml`. Render inyecta automáticamente la variable `PORT`, que SAMP lee mediante `server.port: ${PORT:${SERVER_PORT:8080}}` y respeta HTTPS detrás del proxy con `server.forward-headers-strategy: framework`.

6. Haz clic en **Apply** y espera a que el build de Docker finalice (~3–5 minutos la primera vez) y `/actuator/health` responda **`{"status":"UP"}`**.

---

## Paso 3: Configurar los secretos de GitHub Actions (`scraper.yml`)

El workflow [`.github/workflows/scraper.yml`](../../.github/workflows/scraper.yml) ejecuta el perfil `--spring.profiles.active=scraper` cada **6 horas** (`0 */6 * * *`) y también permite ejecución manual (`workflow_dispatch`).

1. Abre tu repositorio en GitHub: `https://github.com/fran3004/samp`.
2. Ve a **Settings** → **Secrets and variables** → **Actions** → pestaña **Secrets**.
3. Crea los **3 Repository Secrets** usando las mismas credenciales del **Session Pooler IPv4** de Supabase:
   - `SAMP_DB_URL`
   - `SAMP_DB_USERNAME`
   - `SAMP_DB_PASSWORD`
4. Ve a la pestaña **Actions** → selecciona **Scraper Programado SAMP (cada 6 horas)** → clic en **Run workflow** (rama `main`) para probarlo de inmediato.
5. Verifica en los logs del job que las 5 tiendas se procesan en paralelo, que las ofertas reales con imágenes HD se guardan en Supabase y que el proceso termina con código de salida `0`.

---

## Paso 4: Verificación post-despliegue (Smoke Tests)

Una vez Render marque `samp-web` como **Live** en `https://<tu-app>.onrender.com`, comprueba:

1. **Salud del servicio:**
   `GET https://<tu-app>.onrender.com/actuator/health` → debe responder `200 OK` con `{"status":"UP"}`.
2. **Catálogo y búsqueda pública:**
   Abre `/` y busca `Sony` o `Mouse` en `/resultados` verificando precios en COP/USD, imágenes y etiquetas transparentes (`REAL` / `DEMO`).
3. **Autenticación y roles:**
   - Entra en `/entrar` con `comprador@samp.co` / `Comprador2026!` → verifica `/cuenta` (favoritos, alertas, preferencias) y comprueba que `/admin` devuelve `403`.
   - Entra con `admin@samp.co` / `AdminSamp2026!` → verifica `/admin`, lanza una ingesta con la **barra de progreso en vivo** y comprueba el historial de ejecuciones.
4. **Asistente IA y escáner:**
   - Prueba `/asistente` (chat por texto y armado de PC con presupuesto).
   - Prueba `/escanear` (código de barras GTIN `0027242923232` o carga de imagen).
5. **Documentación OpenAPI:**
   - Verifica `https://<tu-app>.onrender.com/swagger-ui.html`.

---

## Solución de problemas frecuentes

| Síntoma | Causa habitual | Solución |
|---|---|---|
| `Network is unreachable` o timeout al conectar a Supabase desde Render / GitHub Actions | Se usó el host directo (`db.*.supabase.co`) que es solo IPv6 | Cambiar `SAMP_DB_URL` y `SAMP_DB_USERNAME` al **Session Pooler IPv4** (`aws-0-us-east-1.pooler.supabase.com:5432` y `postgres.<ref>`). |
| Error `Schema-validation: missing table` al arrancar | `ddl-auto: validate` detectó tablas faltantes en una BD nueva | Si la BD está totalmente vacía, las migraciones `V1`–`V5` se ejecutan automáticamente con Flyway; verifica que el usuario de BD tenga permisos `CREATE` en `public`. |
| La primera carga tarda ~30–50 segundos | Plan **Free** de Render hiberna el contenedor tras 15 minutos sin tráfico | Comportamiento normal del plan gratuito; tras el despertar inicial, las peticiones siguientes responden rápido gracias a Caffeine y `SAMP_THYMELEAF_CACHE=true`. |
| Error de cuota o clave inválida en Gemini | `GEMINI_API_KEY` expirada o sin cuota | SAMP hace fallback automático a `MockAiProvider`, y el administrador puede cambiar el proveedor en vivo desde `/admin` sin reiniciar el contenedor. |
| Tiendas como Temu o Mercado Libre aparecen como `DEMO` | Bloqueo por `robots.txt` o desafío anti-bot JS en origen | Comportamiento ético intencional: SAMP nunca evade captchas ni bloqueos; muestra ofertas reales de Falabella, Amazon y AliExpress y respaldo `DEMO` transparente en las restringidas. |

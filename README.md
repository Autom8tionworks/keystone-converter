# Keystone MPP → XML Converter

A tiny HTTP microservice that converts Microsoft Project `.mpp` (and many other schedule formats) into **MSPDI XML**, which the Keystone app imports. It wraps the open-source **[MPXJ](https://www.mpxj.org/)** library.

Why a separate service? `.mpp` is a proprietary binary format and the only robust reader (MPXJ) is **Java** — it can't run in the browser or on Vercel's serverless functions. So this runs as its own small container that the app calls.

```
mpp-converter/
├─ src/main/java/Converter.java   ← the service (JDK HttpServer + MPXJ)
├─ pom.xml                        ← Maven build (pulls MPXJ 16.4.1 + deps)
├─ Dockerfile                     ← multi-stage build → small JRE image
└─ README.md
```

## What it does

- `POST /convert` with a schedule file as the request body → returns MSPDI XML.
  Accepts `.mpp`, `.mpx`, MSPDI `.xml`, Primavera `.xer`/PMXML, Asta, and more (MPXJ auto-detects the format).
- `GET /` → health check.
- CORS is open (`Access-Control-Allow-Origin: *`) so the browser app can call it.
- Files are processed in memory / temp files and deleted immediately; nothing is stored.

## Deploy to Render (recommended, free tier)

Render builds the Dockerfile for you and gives you an HTTPS URL.

1. Put this `mpp-converter` folder in a **GitHub repo** (its own repo, or a subfolder — see note below).
2. Go to **https://render.com** → sign up / log in (free).
3. **New → Web Service** → connect the GitHub repo.
4. Render auto-detects the **Dockerfile**. Settings:
   - **Runtime:** Docker
   - **Instance type:** Free
   - (Root Directory: set to `mpp-converter` if it's a subfolder of a larger repo.)
5. Click **Create Web Service**. First build takes a few minutes (Maven downloads MPXJ).
6. When it's live you'll get a URL like `https://keystone-converter.onrender.com`.
7. In the Keystone app, import a `.mpp` file — it will ask for the converter URL once; paste that URL. Done.

> **Free-tier note:** Render free web services sleep after ~15 min idle, so the *first* conversion after a nap may take 30–60s to wake. Subsequent conversions are fast.

## Alternative hosts

Any platform that builds a Dockerfile and injects a `PORT` env var works the same way:
- **Railway** (railway.app): New Project → Deploy from repo → it builds the Dockerfile.
- **Google Cloud Run**: `gcloud run deploy --source .` (always-on option, scales to zero).
- **Fly.io**: `fly launch` (detects the Dockerfile).

## Run locally (optional, needs Docker)

```bash
docker build -t keystone-converter .
docker run -p 8080:8080 keystone-converter
# test:
curl -X POST --data-binary @YourPlan.mpp http://localhost:8080/convert -o out.xml
```

## How the app uses it

In Keystone, **Import → pick a `.mpp` file**. The app POSTs the file to `‹your-converter-url›/convert`, receives MSPDI XML, and runs it through the same XML importer used for MS Project XML exports — so milestones, tasks, dates, and resource→owner mapping all come through. The converter URL is remembered in your browser; if a conversion fails it will ask again so you can correct it.

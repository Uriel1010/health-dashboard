# Health Hub mobile web app

The API proxy serves /app/ from the webapp container. The dashboard remains at /.
Both clients use the same account and API. No Apple Health integration is needed.
The four rings show calories, protein, carbs and fat. The fifth value is fiber.
The health tab reads the first device returned by the server and shows the snapshot time.

## Run

Build the frontend locally with `cd frontend && npm ci && npm run build:app`.
Run the normal Compose stack with webapp included, or update the API and webapp
together with `docker compose up -d --build api webapp`. Route /app and /app/*
including sw.js through the existing API ingress. Use HTTPS with the public
origin included in CORS_ALLOWED_ORIGINS and SESSION_COOKIE_SECURE=true.
Do not cache /api/ at the proxy. The worker handles notifications only.
Reading and writing account data requires a network connection.

## Meal push

The existing API outbox supports Android FCM and Web Push independently.
Generate a single persistent VAPID keypair with the API image's Python environment.
Run the following once on the server in a private directory with restricted file
permissions. Keep the resulting file out of source control.

```python
from base64 import urlsafe_b64encode
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.serialization import Encoding, PublicFormat, PrivateFormat, NoEncryption

key = ec.generate_private_key(ec.SECP256R1())
public = key.public_key().public_bytes(Encoding.X962, PublicFormat.UncompressedPoint)
private = key.private_bytes(Encoding.DER, PrivateFormat.PKCS8, NoEncryption())
with open("vapid.env", "x") as f:
    for label, value in [("PUBLIC", public), ("PRIVATE", private)]:
        print("VAPID_" + label + "_KEY=" + urlsafe_b64encode(value).decode().rstrip("="), file=f)
```

Set both values in the API's private .env along with VAPID_SUBJECT=mailto: followed
by a monitored address. Recreate the API. Never put the private key in Vite.
Existing installations must subscribe again after a key rotation or session expiry.

## Device acceptance

1. On iOS 16.4 or later open /app/ in Safari, share, add to Home Screen and launch from the icon.
2. Sign in, enable meal notifications under Settings and grant system permission.
3. Lock the device. Create a meal through the existing integration on the same account.
4. Check that one generic notification arrives, without meal details. Tap to open the correct meal.
5. Disable notifications and repeat. Verify no new alert, then check logout and account switching.
6. Verify that / still opens the dashboard and Android push still works.

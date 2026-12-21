# Campus Sync admin worker

This service listens to Firestore adminJobs and checks each request against
the current Firebase Auth user and college permissions. It runs independently
of the push relay. HTTP exposes only a health check and a wake-up endpoint.

## Render setup

1. Create a Blueprint from the repository root using render.yaml. Confirm
   the free web service plan and tools/admin-worker root directory.
2. Configure FIREBASE_SERVICE_ACCOUNT in Render with a dedicated service
   account for campus-sync-rapid. The worker requires Firebase Authentication
   Admin, Cloud Datastore User and Firebase Cloud Messaging API Admin access. Keep the credential out of Git and
   the Android app. Limit who can change code and deploy this service.
3. Confirm that the live admin rules are already in place. Never deploy
   older Firestore rules as part of a worker release. Stop the laptop
   listener before activating the hosted worker. Run only one instance.
4. Check that GET /healthz returns 200 and GET /wake returns 204. Verify the
   listener started in the logs. Automatic deploys are disabled.
5. In the Android build with admin dashboard support, set ADMIN_RENDER_HOST
   in local.properties to the assigned hostname without a scheme or path,
   for example your-service.onrender.com. Rebuild and install on admin phones.
   This worker alone does not add the dashboard or wake support to a client.

The free instance can sleep after 15 minutes of inactivity. The first request
can take about a minute. The client must wake the service and wait for the
Firestore job result. A successful HTTP response only means the service is up.
Pending jobs expire after five minutes. Check the result before retrying.

## Local checks

Use Node 24.12 or newer in the Node 24 line. From tools/admin-worker run
`npm ci --omit=dev --ignore-scripts` and `npm test`. Tests require no secrets.
With the credential already configured in a trusted environment,
`node render-admin.mjs --check` verifies read access without starting the listener.

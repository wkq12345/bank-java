# Customer and administration portals

For local frontend development, use Node 24 and run `npm ci` from `frontend` after a fresh checkout. This installs React, JSX types and the project TypeScript compiler for VS Code. Run `npm run build` from the same folder to verify type checking and the production bundle.

The signed-out page puts Keycloak sign-in first and keeps service status in the footer. The customer overview displays available balances beside quick actions, with recent activity below. Secondary actions such as freezing an account sit under its details. On smaller screens, the sections stack and navigation scrolls horizontally.

Customers without a profile get a direct link to set up a display name before the account-opening action appears. Money and statement forms preselect the account when there is only one choice.

Light mode is the default, independent of the device theme. The **Dark mode** button sets a preference for the current browser, which applies to the sign-in landing page and both bank-java portals.

Customer money commands show a review step with amount, account and destination before submission. The review retains the original idempotency key for retries. Transfers still use bank-java's simulated reference. React uses the existing session and CSRF contract, and the backend remains responsible for authorization and posting.

The administration workspace shows only the areas available to the signed-in user's roles. It uses tables for records and displays actions alongside the corresponding area. Wide tables can scroll independently on mobile.

The design uses familiar balances-first and quick-action patterns from Malaysian digital banking and a distinct bank-java palette and layout. [Maybank MAE dashboard and Quick Actions](https://www.maybank2u.com.my/maybank2u/malaysia/en/personal/announcements/2023/may/mae-new-look-eng.page) · [CIMB OCTO account overview](https://www.cimb.com.my/en/personal/digital-services/cimb-octo-app.html)

const assert = require('node:assert/strict')
const { randomBytes, createHash } = require('node:crypto')
const { spawnSync } = require('node:child_process')
const { chromium } = require(process.env.BANK_JAVA_PLAYWRIGHT_MODULE || 'playwright-core')

const origin = 'http://127.0.0.1:15173'
const issuer = origin + '/auth/realms/bank-java'
const callback = origin + '/login/oauth2/code/keycloak'

async function accessToken(context) {
  const verifier = randomBytes(48).toString('base64url')
  const state = randomBytes(16).toString('hex')
  const params = new URLSearchParams({
    client_id: 'bank-java-browser', scope: 'openid', response_type: 'code',
    redirect_uri: callback, prompt: 'none', state,
    nonce: randomBytes(16).toString('hex'), code_challenge_method: 'S256',
    code_challenge: createHash('sha256').update(verifier).digest('base64url'),
  })
  const request = await context.request.get(issuer + '/protocol/openid-connect/auth?' + params, { maxRedirects: 0 })
  assert.equal(request.status(), 302)
  const redirect = new URL(request.headers().location)
  assert.equal(redirect.searchParams.get('state'), state)
  const code = redirect.searchParams.get('code')
  assert.ok(code)
  const response = await fetch(issuer + '/protocol/openid-connect/token', {
    method: 'POST', body: new URLSearchParams({
      grant_type: 'authorization_code', client_id: 'bank-java-browser', redirect_uri: callback,
      code, code_verifier: verifier, client_secret: process.env.BANK_JAVA_OIDC_CLIENT_SECRET,
    }),
  })
  assert.equal(response.status, 200)
  return response.json()
}

async function main() {
  const browser = await chromium.launch({ channel: process.env.BANK_JAVA_BROWSER_CHANNEL || 'msedge' })
  try {
    const context = await browser.newContext({ colorScheme: 'dark' })
    const page = await context.newPage()
    assert.equal((await context.request.get(origin + '/api/v1/accounts')).status(), 403)
    await page.goto(origin)
    assert.equal(await page.title(), 'bank-java | Online Banking')
    const theme = page.getByRole('button', { name: 'Dark mode' })
    assert.equal(await theme.getAttribute('aria-pressed'), 'false')
    assert.equal(await page.locator('html').evaluate(root => getComputedStyle(root).colorScheme), 'light')
    await theme.click()
    await page.reload()
    assert.equal(await theme.getAttribute('aria-pressed'), 'true')
    assert.equal(await page.locator('html').evaluate(root => getComputedStyle(root).colorScheme), 'dark')
    await theme.click()
    await page.getByRole('link', { name: 'Sign in or register' }).click()
    assert.equal(new URL(page.url()).searchParams.get('code_challenge_method'), 'S256')
    assert.equal(await page.locator('meta[name="color-scheme"]').getAttribute('content'), 'light')
    await page.getByRole('link', { name: 'Register' }).click()
    const name = 'smoke-' + randomBytes(6).toString('hex')
    const password = randomBytes(25).toString('base64url')
    for (const [selector, value] of Object.entries({
      '#firstName': 'bank-java', '#lastName': 'Smoke', '#email': name + '@example.test',
      '#username': name, '#password': password, '#password-confirm': password,
    })) await page.locator(selector).fill(value)
    await page.locator('input[type=submit]').click()
    await page.getByRole('heading', { name: 'Overview' }).waitFor()
    await page.getByRole('button', { name: 'Set up profile' }).click()
    await page.getByLabel('Display name').fill('bank-java smoke customer')
    await page.getByRole('button', { name: 'Save profile' }).click()
    await page.getByText('Profile saved.').waitFor()
    await page.getByRole('button', { name: 'Accounts', exact: true }).click()
    await page.getByRole('button', { name: 'Open account' }).click()
    await page.getByText('Account opened.').waitFor()
    const [account] = await (await context.request.get(origin + '/api/v1/accounts')).json()
    await page.getByRole('button', { name: 'Move money' }).click()
    await page.locator('select[name="account"]').selectOption(account.id)
    await page.getByLabel('Amount in MYR').fill('25.00')
    await page.getByRole('button', { name: 'Submit deposit' }).click()
    await page.getByRole('heading', { name: 'Review deposit' }).waitFor()
    const [beforeDeposit] = await (await context.request.get(origin + '/api/v1/accounts')).json()
    assert.equal(beforeDeposit.balance, '0.00')
    await page.getByRole('button', { name: 'Edit details' }).click()
    assert.equal(await page.getByLabel('Amount in MYR').inputValue(), '25.00')
    await page.getByRole('button', { name: 'Submit deposit' }).click()
    await page.getByRole('button', { name: 'Confirm deposit' }).click()
    await page.getByText('Transaction completed.').waitFor()
    await page.getByRole('button', { name: 'Payments', exact: true }).click()
    await page.locator('select[name="account"]').selectOption(account.id)
    await page.getByRole('combobox', { name: /^Merchant/ }).selectOption({ label: 'bank-java Books' })
    await page.getByLabel('Amount in MYR').fill('7.50')
    await page.getByRole('button', { name: 'Submit payment' }).click()
    await page.getByRole('button', { name: 'Confirm payment' }).click()
    await page.getByText('Transaction completed.').waitFor()
    const [updated] = await (await context.request.get(origin + '/api/v1/accounts')).json()
    assert.equal(updated.balance, '17.50')
    const today = new Date()
    const tomorrow = new Date(today.getTime() + 86400000)
    const date = value => value.toISOString().slice(0, 10)
    const statement = await context.request.get(origin + '/api/v1/accounts/' + account.id
      + '/statements?from=' + date(today) + '&to=' + date(tomorrow))
    assert.equal(statement.status(), 200)
    assert.match(await statement.text(), /PAYMENT,-7.50,17.50/)
    let hasNotifications = false
    for (let attempt = 0; attempt < 80; attempt++) {
      const inbox = await (await context.request.get(origin + '/api/v1/notifications')).json()
      if (inbox.length > 0) {
        hasNotifications = true
        break
      }
      await new Promise(resolve => setTimeout(resolve, 500))
    }
    assert.ok(hasNotifications, 'The transaction notification should arrive within 40 seconds')
    await page.getByRole('button', { name: 'Notifications', exact: true }).click()
    await page.getByRole('button', { name: 'Mark as read' }).first().waitFor()
    await page.getByRole('button', { name: 'Mark as read' }).first().click()
    await page.getByText('Notification marked as read.').waitFor()
    if (process.env.BANK_JAVA_LOAD_EXE) {
      const tokens = await accessToken(context)
      const result = spawnSync(process.env.BANK_JAVA_LOAD_EXE, ['run', '--no-usage-report', 'tests/load/core-banking.js'], {
        stdio: 'inherit',
        env: {
          ...process.env, BANK_JAVA_LOAD_TOKEN: tokens.access_token, BANK_JAVA_LOAD_ACCOUNT: account.id,
          BANK_JAVA_LOAD_REFRESH_TOKEN: tokens.refresh_token,
          BANK_JAVA_LOAD_TOKEN_LIFETIME: String(tokens.expires_in),
        },
      })
      if (result.error) throw result.error
      assert.equal(result.status, 0)
    }
    await page.getByRole('button', { name: 'Sign out' }).click()
    await page.getByRole('link', { name: 'Sign in or register' }).waitFor()
    console.log('Compose browser smoke passed: theme, registration, PKCE, account, deposit, payment, statement, inbox and logout.')
  } finally {
    await browser.close()
  }
}

main().catch(error => {
  console.error(error.message)
  process.exitCode = 1
})

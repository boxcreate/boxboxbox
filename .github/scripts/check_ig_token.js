// Validates the Instagram Graph API token used by fetch_insta.js.
// Exits with an error, and writes ig_token_problem.txt for the issue body, when the
// token is invalid or expires within WARN_DAYS. The token value is never printed.
const fs = require('fs');
const https = require('https');

const token = process.env.IG_ACCESS_TOKEN;
const appId = process.env.IG_APP_ID;
const appSecret = process.env.IG_APP_SECRET;
const WARN_DAYS = Number(process.env.WARN_DAYS || 14);
const API = 'https://graph.facebook.com/v21.0';

function get(url) {
    return new Promise((resolve, reject) => {
        https.get(url, (res) => {
            let body = '';
            res.on('data', (c) => (body += c));
            res.on('end', () => {
                try { resolve(JSON.parse(body)); } catch (e) { reject(e); }
            });
        }).on('error', reject);
    });
}

function summary(lines) {
    const text = lines.join('\n');
    console.log(text);
    if (process.env.GITHUB_STEP_SUMMARY) fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, text + '\n');
}

function fail(reason) {
    const body = [
        `**Problem:** ${reason}`,
        '',
        'The Instagram feed and reels stop updating until the token is replaced.',
        '',
        'Resolution: generate a new system user token for the app in Meta Business Settings,',
        'update the `IG_ACCESS_TOKEN` repository secret, and re-run the "Instagram token check" workflow.'
    ].join('\n');
    fs.writeFileSync('ig_token_problem.txt', body);
    summary(['## Instagram token: needs attention', '', body]);
    process.exit(1);
}

const fmt = (unix) => new Date(unix * 1000).toISOString().slice(0, 10);

async function main() {
    if (!token) fail('The `IG_ACCESS_TOKEN` secret is missing.');

    // Use the app access token when the app secret is configured; otherwise the token
    // inspects itself, which is permitted for tokens belonging to an app administrator.
    const inspector = appId && appSecret ? `${appId}|${appSecret}` : token;
    const debug = await get(`${API}/debug_token?input_token=${encodeURIComponent(token)}&access_token=${encodeURIComponent(inspector)}`);

    if (debug.error || !debug.data) {
        const me = await get(`${API}/me?fields=id&access_token=${encodeURIComponent(token)}`);
        if (me.error) fail(`Meta rejected the token: ${me.error.message}`);
        summary([
            '## Instagram token: working',
            '',
            `Expiry could not be read (${debug.error ? debug.error.message : 'no data'}).`,
            'Add `IG_APP_ID` and `IG_APP_SECRET` secrets to get expiry warnings.'
        ]);
        return;
    }

    const d = debug.data;
    if (!d.is_valid) fail(`Meta says the token is not valid${d.error ? `: ${d.error.message}` : '.'}`);

    const now = Date.now() / 1000;
    const expires = d.expires_at || 0;              // 0 = never
    const dataAccess = d.data_access_expires_at || 0; // 0 = never
    const deadlines = [expires, dataAccess].filter((t) => t > 0);
    const soonest = deadlines.length ? Math.min(...deadlines) : 0;

    const lines = [
        '## Instagram token',
        '',
        `| | |`,
        `|---|---|`,
        `| Type | ${d.type || 'unknown'} |`,
        `| App | ${d.application || d.app_id || 'unknown'} |`,
        `| Token expires | ${expires ? fmt(expires) : 'never'} |`,
        `| Data access expires | ${dataAccess ? fmt(dataAccess) : 'never'} |`,
        `| Permissions | ${(d.scopes || []).join(', ') || 'unknown'} |`
    ];

    if (soonest) {
        const days = Math.floor((soonest - now) / 86400);
        if (days < WARN_DAYS) {
            summary(lines);
            fail(`The Instagram token stops working in ${days} day(s), on ${fmt(soonest)}.`);
        }
        lines.push('', `Expires in ${days} days.`);
    } else {
        lines.push('', 'This token does not expire.');
    }
    summary(lines);
}

main().catch((e) => fail(`The check itself crashed: ${e.message}`));

// Reports activity metrics for Instagram accounts through business_discovery.
// Usage: CANDIDATES="wtf1official, f1troll" node .github/scripts/check_ig_accounts.js
// Without CANDIDATES, the current feed accounts and a list of candidates are checked.
const fs = require('fs');
const https = require('https');

const token = process.env.IG_ACCESS_TOKEN;
const userId = process.env.IG_USER_ID;
const API = 'https://graph.facebook.com/v21.0';

const CURRENT = [
    'f1', 'motorsportcom', 'lollipopmancomics', 'f1troll', 'racingvacing', 'f1_no_context',
    '5secondpenalty', 'f1humor.official', 'dailyf1center', 'f1memesig', 'f1wow', 'shaaaarl',
    'racingballsf1'
];
const POSSIBLE = [
    'wtf1official', 'f1trollreels', 'planetf1', 'formula1memes', 'f1memes', 'f1.memes', 'f1_memes',
    'f1memesofficial', 'thef1memes', 'the_f1_memes', 'formulamemes', 'f1humour',
    'f1jokes', 'f1unfiltered', 'pitwallmemes', 'f1nocontext', 'nocontextf1', 'memesf1', 'f1meme',
    'f1funny', 'racingmemes', 'motorsportmemes', 'f1laughs', 'formulafunnies', 'grandprixmemes',
    'f1.troll', 'f1trolls', 'f1radiomemes', 'teamradiomemes', 'boxboxmemes', 'f1memesdaily',
    'dailyf1memes', 'f1memeworld', 'gpfans', 'racingnews365', 'thecheckeredflag', 'formulanerds'
];

const fromInput = (process.env.CANDIDATES || '')
    .split(/[\s,]+/)
    .map((s) => s.replace(/^@/, '').trim().toLowerCase())
    .filter(Boolean);
const list = [...new Set(fromInput.length ? fromInput : [...CURRENT, ...POSSIBLE])];

if (!token || !userId) {
    console.error('[ERROR] IG_ACCESS_TOKEN or IG_USER_ID is missing.');
    process.exit(1);
}

function get(url) {
    return new Promise((resolve, reject) => {
        https.get(url, (res) => {
            let body = '';
            res.on('data', (c) => (body += c));
            res.on('end', () => {
                try { resolve({ json: JSON.parse(body), headers: res.headers }); } catch (e) { reject(e); }
            });
        }).on('error', reject);
    });
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function check(username) {
    const fields = `business_discovery.username(${username}){username,name,followers_count,media_count,media.limit(25){timestamp,like_count,comments_count,media_type}}`;
    const { json, headers } = await get(`${API}/${userId}?fields=${encodeURIComponent(fields)}&access_token=${encodeURIComponent(token)}`);
    if (json.error) {
        if (json.error.code === 190) {
            console.error(`[ERROR] Token rejected: ${json.error.message}`);
            process.exit(1);
        }
        return { username, ok: false, note: json.error.message.slice(0, 60), headers };
    }
    const bd = json.business_discovery;
    const media = (bd.media && bd.media.data) || [];
    const now = Date.now();
    const recent = media.filter((m) => now - new Date(m.timestamp) < 30 * 86400e3);
    const avg = (arr, k) => (arr.length ? Math.round(arr.reduce((s, m) => s + (m[k] || 0), 0) / arr.length) : 0);
    const last = media[0] ? new Date(media[0].timestamp) : null;
    const daysSinceLast = last ? Math.floor((now - last) / 86400e3) : null;
    const videoShare = media.length ? Math.round((100 * media.filter((m) => m.media_type === 'VIDEO').length) / media.length) : 0;
    const row = {
        username,
        ok: true,
        followers: bd.followers_count || 0,
        posts30: recent.length,
        avgLikes: avg(media, 'like_count'),
        avgComments: avg(media, 'comments_count'),
        videoShare,
        daysSinceLast,
        current: CURRENT.includes(username)
    };
    row.verdict = row.posts30 >= 8 && row.daysSinceLast !== null && row.daysSinceLast <= 7 && row.avgLikes >= 1000
        ? 'good' : row.posts30 >= 3 ? 'ok' : 'quiet';
    return { ...row, headers };
}

(async () => {
    const rows = [];
    for (const username of list) {
        try {
            const { headers, ...row } = await check(username);
            rows.push(row);
            console.log(`${row.ok ? '[OK]     ' : '[MISSING]'} @${username}${row.ok ? `  ${row.followers} followers, ${row.posts30} posts/30d, ${row.avgLikes} avg likes` : `  ${row.note}`}`);
            let delay = 1500;
            try {
                const usage = JSON.parse(headers['x-business-use-case-usage'] || 'null');
                const first = usage && Object.values(usage)[0];
                const cpu = Array.isArray(first) ? first[0].total_cputime : 0;
                if (cpu > 80) delay = 60000;
            } catch (e) { /* ignore */ }
            await sleep(delay);
        } catch (e) {
            rows.push({ username, ok: false, note: e.message.slice(0, 60) });
        }
    }

    const found = rows.filter((r) => r.ok).sort((a, b) => b.avgLikes - a.avgLikes);
    const missing = rows.filter((r) => !r.ok);
    const out = [
        '## Instagram accounts',
        '',
        '| Account | In list | Verdict | Followers | Posts, 30 days | Avg likes | Avg comments | Video % | Days since last post |',
        '|---|---|---|---|---|---|---|---|---|',
        ...found.map((r) => `| @${r.username} | ${r.current ? 'yes' : ''} | ${r.verdict} | ${r.followers.toLocaleString('en')} | ${r.posts30} | ${r.avgLikes.toLocaleString('en')} | ${r.avgComments} | ${r.videoShare} | ${r.daysSinceLast ?? '–'} |`),
        '',
        `**Not readable (${missing.length}):** ${missing.map((r) => `@${r.username}`).join(', ') || 'none'}`,
        '',
        'Not readable means the account does not exist, was renamed, or is a personal account.'
    ].join('\n');
    console.log('\n' + out);
    console.log('\nJSON_REPORT ' + JSON.stringify(rows));
    if (process.env.GITHUB_STEP_SUMMARY) fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, out + '\n');
})();

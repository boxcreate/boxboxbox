const fs = require('fs');
const https = require('https');

// Configuration
const MAX_FEED_POSTS = 300;
const FEED_FILE = 'data/f1_feed.json';        // Mixed content (images + videos)
const REELS_FILE = 'data/f1_reels.json';      // Videos only
const ARCHIVE_FILE = 'data/f1_archive.json';  // Full history

// Account lists
const OFFICIAL_ACCOUNTS = [
    'f1', 'motorsportcom'
];

const MEME_ACCOUNTS = [
    'lollipopmancomics', 'f1troll', 'racingvacing',
    'f1_no_context', '5secondpenalty', 'f1humor.official',
    'dailyf1center', 'f1memesig', 'f1wow', 'shaaaarl', 'racingballsf1'
];

const ALL_ACCOUNTS = [...OFFICIAL_ACCOUNTS, ...MEME_ACCOUNTS];

// Credentials
const token = process.env.IG_ACCESS_TOKEN;
const userId = process.env.IG_USER_ID;

if (!token || !userId) {
    console.error("[ERROR] Secrets missing (IG_ACCESS_TOKEN or IG_USER_ID).");
    process.exit(1);
}

// Performs an HTTPS GET request and resolves with the parsed JSON body and response headers.
function fetchJson(url) {
    return new Promise((resolve, reject) => {
        https.get(url, (res) => {
            let data = '';
            res.on('data', chunk => data += chunk);
            res.on('end', () => {
                try {
                    const json = JSON.parse(data);
                    if (json.error) {
                        const err = new Error(json.error.message);
                        err.code = json.error.code;
                        err.subcode = json.error.error_subcode;
                        reject(err);
                    }
                    else resolve({ json, headers: res.headers });
                } catch (e) {
                    reject(e);
                }
            });
        }).on('error', reject);
    });
}

// Detects the caption language with a dependency-free heuristic.
function detectLanguage(text) {
    if (!text) return 'en'; // Default to English if no caption

    const lowerText = text.toLowerCase();

    // Spanish indicators
    const spanishPatterns = [
        /\b(año|día|está|más|así|también|sólo|cómo|después|número|equipo|temporada|piloto)\b/i,
        /[¿¡]/,  // Spanish punctuation
        /ñ/i     // Spanish character
    ];

    // Portuguese indicators
    const portuguesePatterns = [
        /\b(não|está|é|são|com|para|pelo|pela|também|após|número)\b/i,
        /ã|õ|ç/i  // Portuguese characters
    ];

    // Check Spanish
    const spanishScore = spanishPatterns.filter(pattern => pattern.test(text)).length;

    // Check Portuguese
    const portugueseScore = portuguesePatterns.filter(pattern => pattern.test(text)).length;

    // Determine language
    if (spanishScore >= 2) return 'es';
    if (portugueseScore >= 2) return 'pt';
    if (spanishScore === 1 || portugueseScore === 1) {
        // If only 1 match, check for English indicators
        const englishPatterns = /\b(the|and|for|with|this|that|from|will|race|team|driver)\b/i;
        if (englishPatterns.test(text)) return 'en';
        return spanishScore > 0 ? 'es' : 'pt';
    }

    return 'en'; // Default to English
}

async function run() {
    try {
        console.log(`[INFO] Fetching from ${ALL_ACCOUNTS.length} accounts...`);

        // 1. Fetch accounts sequentially to stay within rate limits.
        const fields = 'media.limit(25){id,caption,media_url,thumbnail_url,permalink,media_type,timestamp,like_count,comments_count,children{id,media_type,media_url,thumbnail_url,timestamp}}';
        let allPosts = [];
        const failedAccounts = [];

        for (const username of ALL_ACCOUNTS) {
            try {
                console.log(`   - Fetching @${username}...`);
                const url = `https://graph.facebook.com/v21.0/${userId}?fields=business_discovery.username(${username}){${fields}}&access_token=${token}`;

                const { json, headers } = await fetchJson(url);
                const posts = json.business_discovery.media.data;

                // Add author field to each post
                const processedPosts = posts.map(post => ({
                    ...post,
                    author: username,
                    language: detectLanguage(post.caption)
                }));

                allPosts = allPosts.concat(processedPosts);

                // Back off based on the business use case usage header.
                let delay = 2000;

                // Check 'x-business-use-case-usage' header
                // Format: [{"id":"...","call_count":10,"total_cputime":15,"total_time":15,"type":"business_discovery"}]
                const usageHeader = headers['x-business-use-case-usage'];
                if (usageHeader) {
                    try {
                        const usageData = JSON.parse(usageHeader);
                        if (usageData && usageData.length > 0) {
                            const cpuTime = usageData[0].total_cputime; // Percentage used
                            console.log(`     [INFO] API Usage: ${cpuTime}%`);

                            if (cpuTime > 90) {
                                console.warn(`     [WARN] API usage above 90%. Pausing for 2 minutes.`);
                                delay = 120000; // 2 minutes
                            } else if (cpuTime > 80) {
                                console.warn(`     [WARN] API usage above 80%. Pausing for 30 seconds.`);
                                delay = 30000; // 30 seconds
                            }
                        }
                    } catch (e) {
                        // Ignore header parse error
                    }
                }

                // Wait
                if (delay > 2000) console.log(`     ⏳ Pausing for ${delay / 1000}s...`);
                await new Promise(r => setTimeout(r, delay));

            } catch (error) {
                // Error code 190 means the access token is expired or revoked. All remaining
                // requests would fail, so exit with an error without modifying the feed files.
                if (error.code === 190) {
                    console.error(`[ERROR] Instagram access token is no longer valid: ${error.message}`);
                    console.error('[ERROR] Feed files were not modified. Replace the IG_ACCESS_TOKEN secret and re-run the workflow.');
                    process.exit(1);
                }
                const hint = /invalid user id/i.test(error.message)
                    ? ' (account renamed, deleted or not a business or creator account)'
                    : '';
                console.warn(`[WARN] Failed to fetch @${username}: ${error.message}${hint}`);
                failedAccounts.push(username);
                // Continue to next account
            }
        }

        console.log(`[INFO] Fetched ${allPosts.length} total posts from ${ALL_ACCOUNTS.length} accounts.`);
        if (failedAccounts.length > 0) {
            console.warn(`[WARN] ${failedAccounts.length} account(s) failed: ${failedAccounts.join(', ')}`);
        }

        // An empty result means the API is unavailable or every account failed. Keep the
        // existing feed files and exit with an error.
        if (allPosts.length === 0) {
            console.error('[ERROR] No posts fetched from any account. Keeping the existing feed files.');
            process.exit(1);
        }

        // 2. Keep English posts only.
        const englishPosts = allPosts.filter(p => p.language === 'en');
        console.log(`[INFO] Language filtered: ${englishPosts.length} English posts (${allPosts.length - englishPosts.length} filtered out)`);

        allPosts = englishPosts;

        // 3. Load existing data.
        let existingFeed = [];
        let existingArchive = [];

        if (fs.existsSync(FEED_FILE)) {
            try {
                existingFeed = JSON.parse(fs.readFileSync(FEED_FILE, 'utf8'));
            } catch (e) { console.warn("[WARN] Corrupt feed file, starting fresh."); }
        }

        if (fs.existsSync(ARCHIVE_FILE)) {
            try {
                existingArchive = JSON.parse(fs.readFileSync(ARCHIVE_FILE, 'utf8'));
            } catch (e) { console.warn("[WARN] Corrupt archive file, starting fresh."); }
        }

        // 4. Merge new and existing posts.
        const feedMap = new Map();
        const archiveMap = new Map();
        const freshPostIds = new Set(); // Track posts with fresh URLs

        // Existing data
        existingFeed.forEach(p => feedMap.set(p.id, p));
        existingArchive.forEach(p => archiveMap.set(p.id, p));

        // New data (overwrites to update metrics AND URLs)
        allPosts.forEach(p => {
            feedMap.set(p.id, p);
            archiveMap.set(p.id, p);
            freshPostIds.add(p.id); // Mark as having fresh URLs
        });

        // 5. Deduplicate, and attach audio from video duplicates to image posts.
        const groupedPosts = new Map();
        const ungroupedPosts = []; // Posts with null/empty captions - can't be grouped reliably

        // Group by Author + Caption (first 50 chars)
        // Skip posts with null/empty captions to avoid false matches
        Array.from(feedMap.values()).forEach(post => {
            const captionKey = post.caption ? post.caption.substring(0, 50).trim() : '';

            // If caption is empty or too short, don't group - keep separately
            if (!captionKey || captionKey.length < 10) {
                ungroupedPosts.push(post);
                return;
            }

            const key = `${post.author}|${captionKey}`;

            if (!groupedPosts.has(key)) {
                groupedPosts.set(key, []);
            }
            groupedPosts.get(key).push(post);
        });

        const finalFeedList = [];

        groupedPosts.forEach((group, key) => {
            // If we have multiple posts in a group, handle deduplication
            if (group.length > 1) {
                // Sort by timestamp (newest first) for deduplication
                group.sort((a, b) => new Date(b.timestamp) - new Date(a.timestamp));

                const videoPost = group.find(p => p.media_type === 'VIDEO');
                const imagePost = group.find(p => p.media_type === 'IMAGE' || p.media_type === 'CAROUSEL_ALBUM');

                if (videoPost && imagePost) {
                    // Case 1: VIDEO + IMAGE/CAROUSEL - merge audio
                    console.log(`[INFO] Merging audio from Video ${videoPost.id} to ${imagePost.media_type} ${imagePost.id}`);
                    imagePost.audio_url = videoPost.media_url;
                    finalFeedList.push(imagePost);
                } else {
                    // Case 2: Same-type duplicates - keep only the newest one
                    console.log(`[INFO] Deduplicating ${group.length} posts for "${key.substring(0, 50)}..." - keeping newest`);
                    finalFeedList.push(group[0]); // Already sorted, so first is newest
                }
            } else {
                // Single post, keep it
                finalFeedList.push(group[0]);
            }
        });

        // Add back ungrouped posts (those with null/empty captions)
        ungroupedPosts.forEach(post => finalFeedList.push(post));

        // 6. Sort newest first.
        const sortedFeed = finalFeedList
            .sort((a, b) => new Date(b.timestamp) - new Date(a.timestamp));

        const sortedArchive = Array.from(archiveMap.values())
            .sort((a, b) => new Date(b.timestamp) - new Date(a.timestamp));

        // 7. Write the output files.

        // A) Mixed feed (f1_feed.json): images and videos.
        // Instagram CDN URLs expire after several hours, so only posts fetched in this run are included.
        const staleCount = { images: 0, videos: 0, carousels: 0 };
        const finalFeed = sortedFeed
            .filter(p => {
                // Exclude posts whose media URLs were not refreshed in this run.
                if (!freshPostIds.has(p.id)) {
                    if (p.media_type === 'VIDEO') staleCount.videos++;
                    else if (p.media_type === 'CAROUSEL_ALBUM') staleCount.carousels++;
                    else staleCount.images++;
                    return false;
                }
                return true;
            })
            .slice(0, MAX_FEED_POSTS);

        if (staleCount.images + staleCount.videos + staleCount.carousels > 0) {
            console.log(`   ⏭️ Filtered stale posts: ${staleCount.images} images, ${staleCount.videos} videos, ${staleCount.carousels} carousels`);
        }
        fs.writeFileSync(FEED_FILE, JSON.stringify(finalFeed, null, 2));
        console.log(`[INFO] Saved ${finalFeed.length} posts to ${FEED_FILE}`);

        // B) Reels feed (f1_reels.json): posts with video content and refreshed URLs.
        const videoFeed = sortedFeed
            .filter(p => {
                // Exclude posts whose media URLs were not refreshed in this run.
                if (!freshPostIds.has(p.id)) {
                    console.log(`   ⏭️ Skipping stale URL post: ${p.id}`);
                    return false;
                }

                // Video posts are always included.
                if (p.media_type === 'VIDEO') return true;

                // Carousels are included only when they contain at least one video.
                if (p.media_type === 'CAROUSEL_ALBUM') {
                    const hasVideoChild = p.children?.data?.some(child => child.media_type === 'VIDEO');
                    if (!hasVideoChild) {
                        console.log(`   ⏭️ Skipping image-only carousel: ${p.id}`);
                    }
                    return hasVideoChild;
                }

                return false;
            })
            .slice(0, MAX_FEED_POSTS);
        fs.writeFileSync(REELS_FILE, JSON.stringify(videoFeed, null, 2));
        console.log(`[INFO] Saved ${videoFeed.length} reels (videos only) to ${REELS_FILE}`);

        // C) Full archive (f1_archive.json).
        fs.writeFileSync(ARCHIVE_FILE, JSON.stringify(sortedArchive, null, 2));
        console.log(`[INFO] Saved ${sortedArchive.length} posts to ${ARCHIVE_FILE}`);

        // 8. Summary.
        console.log(`\n[INFO] Summary:`);
        console.log(`   - Total accounts: ${ALL_ACCOUNTS.length}`);
        console.log(`   - Mixed feed: ${finalFeed.length} posts`);
        console.log(`   - Reels feed: ${videoFeed.length} videos`);
        console.log(`   - Archive: ${sortedArchive.length} items`);

    } catch (error) {
        console.error("[ERROR] Failed:", error.message);
        process.exit(1);
    }
}

run();

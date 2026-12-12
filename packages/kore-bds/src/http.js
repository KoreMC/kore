// What kore-bds asks of the web, through one fetch that tests replace, so none of them reach the network.

let fetcher = (...args) => globalThis.fetch(...args);

/** Has kore-bds fetch through [replacement], as a test does. */
export function useFetch(replacement) {
	fetcher = replacement;
}

/** Fetches [url], saying who's asking, as GitHub's API needs. */
export function get(url, headers = {}) {
	return fetcher(url, { headers: { 'User-Agent': 'kore-bds', ...headers } });
}

/** The JSON at [url], or null if there's nothing there. */
export async function getJson(url, headers = {}) {
	const response = await get(url, { Accept: 'application/json', ...headers });
	if (response.status === 404) return null;
	if (!response.ok) throw new Error(`${url} answered ${response.status} ${response.statusText}`);
	return response.json();
}

import { BACKEND_URL } from '$app/env/private';
import { redirect } from '@sveltejs/kit';
import type { Handle, HandleFetch } from '@sveltejs/kit/hooks';
import { me, person } from '#lib/server/backend.js';
import { parseTheme, THEME_COOKIE } from '#lib/theme.js';

/** Pages shown without logging in. */
const PUBLIC_PATHS = new Set(['/login', '/signup', '/download']);

/** Pages for someone logged in before they are in an organisation. */
const BEFORE_ORGANISATION = new Set([...PUBLIC_PATHS, '/choose-organisation']);

export const handle: Handle = async ({ event, resolve }) => {
	// SvelteKit doesn't catch what this hook throws for a path it can't decode
	// (such as /%c0): the process would exit.
	try {
		decodeURI(event.url.pathname);
	} catch {
		return new Response('Bad Request', { status: 400 });
	}

	const theme = parseTheme(event.cookies.get(THEME_COOKIE));
	event.locals.theme = theme;

	// Everything else needs a login: send the browser to the login page, which
	// brings it back here afterwards. Public pages still know who is logged in.
	event.locals.account = await me(event.fetch);
	event.locals.person = event.locals.account ? null : await person(event.fetch);
	const returnTo = event.url.pathname + event.url.search;
	if (event.locals.person) {
		// Logged in, but in no organisation yet: they choose one first.
		if (!BEFORE_ORGANISATION.has(event.url.pathname)) {
			redirect(303, `/choose-organisation?${new URLSearchParams({ return_to: returnTo })}`);
		}
	} else if (!event.locals.account && !PUBLIC_PATHS.has(event.url.pathname)) {
		redirect(303, `/login?${new URLSearchParams({ return_to: returnTo })}`);
	}

	// Renders the user's theme choice on <html>, so the page never shows the
	// other theme first.
	const response = await resolve(event, {
		transformPageChunk: ({ html }) =>
			html.replace('%fleetranger.theme%', theme === 'system' ? '' : `data-theme="${theme}"`)
	});
	// No page may be shown inside another site's frame, where a click on, say,
	// Allow could be tricked out of the user (clickjacking).
	response.headers.set('content-security-policy', "frame-ancestors 'none'");
	response.headers.set('x-frame-options', 'DENY');
	return response;
};

/** Calls to the backend act for the browser: they carry its cookies and address. */
export const handleFetch: HandleFetch = async ({ event, request, fetch }) => {
	if (request.url.startsWith(`${BACKEND_URL}/`)) {
		const cookie = event.request.headers.get('cookie');
		if (cookie) request.headers.set('cookie', cookie);
		request.headers.set('x-forwarded-for', event.getClientAddress());
	}
	return fetch(request);
};

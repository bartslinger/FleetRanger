import { renameSync, rmdirSync } from 'node:fs';
import adapter from '@sveltejs/adapter-node';
import { sveltekit } from '@sveltejs/kit/vite';
import sbom from 'rollup-plugin-sbom';
import { defineConfig } from 'vite';

// In development the browser talks to Vite only. Backend routes are proxied, so
// cookies and login behave as in production, where nginx routes by path.
const backendUrl = process.env.BACKEND_URL ?? 'http://127.0.0.1:8080';

// The client's SBOM lists packages that only run in the browser, so scanners
// need it, but everything in the client build is served: it moves next to the
// server's before the adapter lists the files to serve.
const node = adapter();
const nodeWithSboms: typeof node = {
	...node,
	async adapt(builder) {
		const clientSboms = `${builder.getClientDirectory()}/cyclonedx`;
		renameSync(
			`${clientSboms}/bom.cdx.json`,
			`${builder.getServerDirectory()}/cyclonedx/client.cdx.json`
		);
		rmdirSync(clientSboms);
		await node.adapt(builder);
	}
};

export default defineConfig({
	plugins: [
		sveltekit({
			compilerOptions: {
				// Force runes mode for the project, except for libraries. Can be removed in svelte 6.
				runes: ({ filename }) =>
					filename.split(/[/\\]/).includes('node_modules') ? undefined : true
			},
			adapter: nodeWithSboms
		}),
		// CycloneDX SBOMs of the bundled packages, in build/server/cyclonedx: bom.cdx.json (server)
		// and client.cdx.json, so vulnerability scanners see what the image contains.
		sbom({ outFilename: 'bom.cdx', includeWellKnown: false })
	],
	server: {
		proxy: {
			'/api': backendUrl,
			'/auth': backendUrl,
			// AI assistants: the MCP server and how they find its OAuth.
			'/mcp': backendUrl,
			'/.well-known/oauth-authorization-server': backendUrl,
			'/.well-known/oauth-protected-resource': backendUrl
		},
		// File change events may not cross the VM's shared folder; set VITE_POLL=1 to poll instead.
		watch: process.env.VITE_POLL ? { usePolling: true, interval: 300 } : undefined
	}
});

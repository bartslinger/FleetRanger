<!--
	The consent page: an app (e.g. an AI assistant) asks to act for the user.
	It lists what the app will and won't be able to do: read what the user
	sees, but change nothing, and get flight tracks only when it asks for them.
-->
<script lang="ts">
	import Button from '#lib/ui/Button.svelte';
	import Column from '#lib/ui/Column.svelte';
	import DecisionTile from '#lib/ui/DecisionTile.svelte';
	import Grid from '#lib/ui/Grid.svelte';
	import InlineNotification from '#lib/ui/InlineNotification.svelte';
	import PermissionList from '#lib/ui/PermissionList.svelte';
	import type { PageProps } from './$types';

	let { data, form }: PageProps = $props();

	/** What each scope lets an app do. */
	const ABILITIES: Record<string, string> = {
		// The public API's; assistants over MCP ask for some of them too.
		'sessions:list':
			'Read the sessions you can see in FleetRanger: their figures, pilots and areas',
		'sessions:read':
			'Read the sessions you can see in FleetRanger, with their figures, pilots, areas and comments',
		'flights:list': 'Read the flights you can see: their times, pilots, equipment and areas',
		'flights:read':
			'Read the flights you can see, with their tracks, including takeoff and landing points',
		'groups:list': 'Read the list of groups',
		'areas:list': 'Read the list of areas',
		'areas:read': 'Read the areas, with their boundaries',
		'equipment:list': 'Read the lists of drones, controllers and batteries'
	};

	// The app has the user's own access, read only, and tracks only with
	// flights:read.
	const limits = $derived(
		data.request?.scopes.includes('flights:read')
			? ['Change anything']
			: ['Change anything', 'See flight tracks or takeoff points']
	);

	// The answer goes with the app's request as the server checked it, never
	// the raw query, which could name another action.
	const action = (name: string) => `?${data.query}&/${name}`;
</script>

<svelte:head>
	<title>Connect an app · FleetRanger</title>
</svelte:head>

<!-- Centred on six of the grid's columns (all on phones). -->
<Grid>
	<Column md={6} mdOffset={1} lg={6} lgOffset={5}>
		{#if data.request}
			{@const app = data.request.app}
			<!-- The name is only what the app says; its address, where it sends
			     you back, is who it is. -->
			<DecisionTile
				title="Connect {app} to FleetRanger?"
				description="{data.request.host} wants to read your flight data, as {data.account?.name}."
				helper={data.account?.impersonated_by
					? `What ${app} reads is sent to ${app}. It stays connected as ${data.account.name} until you stop impersonating.`
					: `What ${app} reads is sent to ${app}. You can disconnect it under Connected apps.`}
			>
				<PermissionList
					heading="{app} will be able to"
					items={data.request.scopes.map((scope) => ABILITIES[scope] ?? scope)}
					granted
				/>
				<PermissionList heading="{app} won’t be able to" items={limits} granted={false} />
				{#if form?.problem}
					<InlineNotification kind="error" title={form.problem} />
				{/if}
				{#snippet actions()}
					<form method="POST" action={action('allow')}>
						<Button type="submit">Allow</Button>
					</form>
					<form method="POST" action={action('cancel')}>
						<Button type="submit" kind="secondary">Cancel</Button>
					</form>
				{/snippet}
			</DecisionTile>
		{:else}
			<DecisionTile title="This app can’t connect">
				<InlineNotification kind="error" title={data.problem ?? 'Invalid request'}>
					Go back to the app and try again. If it keeps happening, the app may not work with
					FleetRanger.
				</InlineNotification>
			</DecisionTile>
		{/if}
	</Column>
</Grid>

import { rmSync } from 'node:fs';

export default function globalSetup(): void {
  rmSync('.scenario.json', { force: true });
}

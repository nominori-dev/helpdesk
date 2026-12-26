import { Bell, Bug, ChartColumn, Cloud, Code, Database, Flag, type LucideIcon, Mail, MessageSquare, Plug, Shield, Ticket, Users, Wrench } from 'lucide-react'
import type { PluginManifestIcon } from '@/lib/api/generated/model'

export const PLUGIN_ICON: Record<PluginManifestIcon, LucideIcon> = {
  plug: Plug, bell: Bell, bug: Bug, chart: ChartColumn, chat: MessageSquare, cloud: Cloud, code: Code, database: Database, flag: Flag,
  mail: Mail, shield: Shield, ticket: Ticket, users: Users, wrench: Wrench,
}

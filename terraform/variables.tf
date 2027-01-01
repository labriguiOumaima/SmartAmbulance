variable "subscription_id" {
  description = "Identifiant de l'abonnement Azure"
  type        = string
}

variable "resource_group_name" {
  description = "Nom du groupe de ressources Azure"
  type        = string
}

variable "vm_name" {
  description = "Nom de la VM SmartAmbulance"
  type        = string
  default     = "vm-smartambulance"
}

variable "monitoring_enabled" {
  description = "Activer les alertes de monitoring"
  type        = bool
  default     = true
}

variable "cpu_threshold" {
  description = "Seuil maximal CPU en pourcentage"
  type        = number
  default     = 80
}

variable "memory_threshold" {
  description = "Seuil maximal d'utilisation RAM en pourcentage"
  type        = number
  default     = 80
}

variable "evaluation_frequency" {
  description = "Fréquence de vérification en minutes"
  type        = number
  default     = 5
}

variable "availability_alert_enabled" {
  description = "Activer l'alerte de disponibilité"
  type        = bool
  default     = true
}
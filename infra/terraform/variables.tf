variable "region" {
  description = "Approved AWS Region"
  type        = string
}

variable "ami_id" {
  description = "Approved x86-64 Linux AMI with Docker Compose and SSM Agent"
  type        = string
}

variable "private_subnet_id" {
  description = "Existing private subnet with approved outbound HTTPS connectivity"
  type        = string
}

variable "vpc_id" {
  description = "Existing VPC that owns the private subnet"
  type        = string
}

variable "ssm_instance_profile" {
  description = "Existing instance profile authorized for Systems Manager"
  type        = string
}

variable "instance_type" {
  description = "Demo host instance type to validate in the approved Region"
  type        = string
  default     = "m7i.large"
}
